package com.hanmadi.butler.core.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.hanmadi.butler.common.Hashes;
import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException;
import com.hanmadi.butler.core.llm.LlmModels.Mode;
import com.hanmadi.butler.core.llm.LlmModels.Props;
import com.hanmadi.butler.core.llm.LlmModels.Source;

/**
 * live / record / replay 3모드(FR-09). 모드는 실행 중에도 바꿀 수 있다(GET/POST /api/llm/mode).
 * - LIVE: API 호출만
 * - RECORD: API 호출 후 (scenarioKey, inputHash)로 llm_recording에 저장
 * - REPLAY: 저장된 응답만 돌려준다. 없으면 LlmUnavailableException → 호출한 쪽이 템플릿으로 대체
 * inputHash = SHA-256(model, promptVersion, effort, maxTokens, system, user). 프롬프트를 바꾸면 해시가 바뀐다.
 * 녹화본은 seed/recordings/*.json으로 내보내 저장소에 커밋하고, 기동 시 다시 읽어 다른 PC(현장 노트북)에서도 같은 답을 낸다.
 */
@Service
public class LlmGateway {

    private static final Logger log = LoggerFactory.getLogger(LlmGateway.class);

    private final Props props;
    private final LlmRecordingRepository recordings;
    private final ObjectProvider<LiveLlmClient> liveOverride;
    private final String apiKey;
    private final ObjectMapper om;
    private final Clock clock;
    private volatile Mode mode;
    private volatile LiveLlmClient live;
    /** 이번 실행에서 이미 녹화한 해시. 평가처럼 같은 요청이 여러 번 나와도 유료 호출은 한 번만 한다. */
    private final java.util.Set<String> recordedThisRun = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private final TransactionTemplate tx;

    public LlmGateway(Props props, LlmRecordingRepository recordings, ObjectProvider<LiveLlmClient> liveOverride,
                      ObjectMapper om, Clock clock, TransactionTemplate tx,
                      @Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        this.tx = tx;
        this.apiKey = apiKey;
        this.props = props;
        this.recordings = recordings;
        this.liveOverride = liveOverride;
        this.om = om;
        this.clock = clock;
        this.mode = props.mode();
    }

    public Mode mode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    /** 키가 있거나 테스트용 live 클라이언트가 주입됐는가. */
    public boolean liveAvailable() {
        return liveOverride.getIfAvailable() != null || hasApiKey();
    }

    /** 모델 호출은 트랜잭션 밖에서 한다(응답을 기다리며 커넥션을 잡지 않게). 녹화본 교체만 한 트랜잭션이다. */
    public LlmResponse complete(LlmRequest request) {
        String hash = inputHash(request);
        if (mode == Mode.REPLAY || !liveAvailable()) {
            return recordings.findFirstByInputHashOrderByIdDesc(hash)
                    .map(r -> new LlmResponse(r.getResponse().path("text").asText(), r.getModel(), Source.REPLAYED,
                            r.getResponse().path("stopReason").asText("end_turn"),
                            r.getResponse().path("inputTokens").asLong(0), r.getResponse().path("outputTokens").asLong(0)))
                    .orElseThrow(() -> new LlmUnavailableException(
                            "녹화된 응답이 없다(" + request.scenarioKey() + ", " + hash.substring(0, 12) + ")", null));
        }
        if (mode == Mode.RECORD && recordedThisRun.contains(hash)) {
            var again = recordings.findFirstByInputHashOrderByIdDesc(hash);
            if (again.isPresent()) {
                var r = again.get();
                return new LlmResponse(r.getResponse().path("text").asText(), r.getModel(), Source.RECORDED,
                        r.getResponse().path("stopReason").asText("end_turn"), 0, 0);
            }
        }
        LlmResponse res = liveClient().complete(request);
        if (mode == Mode.RECORD) {
            recordedThisRun.add(hash);
            JsonNode req = om.valueToTree(new Object[] {props.model(), props.promptVersion(), props.effort(),
                    props.maxTokens(), request.system(), request.user()});
            var body = om.createObjectNode().put("text", res.text()).put("stopReason", res.stopReason())
                    .put("inputTokens", res.inputTokens()).put("outputTokens", res.outputTokens());
            tx.executeWithoutResult(status -> {
                recordings.findByScenarioKeyAndInputHash(request.scenarioKey(), hash).ifPresent(recordings::delete);
                recordings.flush();
                recordings.save(new LlmRecording(request.scenarioKey(), hash, props.promptVersion(), res.model(), req,
                        body, LocalDateTime.now(clock)));
            });
            return new LlmResponse(res.text(), res.model(), Source.RECORDED, res.stopReason(), res.inputTokens(),
                    res.outputTokens());
        }
        return res;
    }

    public String inputHash(LlmRequest r) {
        return Hashes.sha256(String.join("\u0000", props.model(), props.promptVersion(), props.effort(),
                String.valueOf(props.maxTokens()), r.system(), r.user()));
    }

    /** 녹화본을 seed/recordings/{scenario}-{hash12}.json으로 내보낸다. @return 내보낸 파일 수 */
    @Transactional(readOnly = true)
    public int exportRecordings() {
        return exportRecordingsTo(Path.of(props.recordingsDir()));
    }

    @Transactional(readOnly = true)
    public int exportRecordingsTo(Path dir) {
        try {
            Files.createDirectories(dir);
            int n = 0;
            for (LlmRecording r : recordings.findAll()) {
                var node = om.createObjectNode().put("scenarioKey", r.getScenarioKey())
                        .put("inputHash", r.getInputHash()).put("promptVersion", r.getPromptVersion())
                        .put("model", r.getModel()).put("recordedAt", r.getRecordedAt().toString());
                node.set("request", r.getRequest());
                node.set("response", r.getResponse());
                Files.writeString(dir.resolve(r.getScenarioKey() + "-" + r.getInputHash().substring(0, 12) + ".json"),
                        om.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsString(node),
                        StandardCharsets.UTF_8);
                n++;
            }
            return n;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** seed/recordings/*.json을 DB에 넣는다(이미 있으면 건너뜀). @return 새로 넣은 수 */
    @Transactional
    public int importRecordings() {
        return importRecordingsFrom(Path.of(props.recordingsDir()));
    }

    @Transactional
    public int importRecordingsFrom(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        int n = 0;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonNode node = om.readTree(Files.readString(f, StandardCharsets.UTF_8));
                String key = node.path("scenarioKey").asText();
                String hash = node.path("inputHash").asText();
                if (recordings.findByScenarioKeyAndInputHash(key, hash).isPresent()) {
                    continue;
                }
                recordings.save(new LlmRecording(key, hash, node.path("promptVersion").asText(),
                        node.path("model").asText(), node.path("request"), node.path("response"),
                        LocalDateTime.parse(node.path("recordedAt").asText())));
                n++;
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (n > 0) {
            log.info("LLM 녹화본 {}건을 {}에서 읽었다", n, dir);
        }
        return n;
    }

    private LiveLlmClient liveClient() {
        LiveLlmClient override = liveOverride.getIfAvailable();
        if (override != null) {
            return override;
        }
        if (live == null) {
            synchronized (this) {
                if (live == null) {
                    live = new AnthropicLlmClient(props, apiKey);
                }
            }
        }
        return live;
    }

    private boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    List<LlmRecording> all() {
        return recordings.findAll();
    }
}
