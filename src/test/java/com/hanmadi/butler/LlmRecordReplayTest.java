package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.core.assistant.AssistantModels.AnswerSource;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.core.llm.LlmModels.Mode;
import com.hanmadi.butler.core.llm.LlmRecordingRepository;
import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.support.FakeLiveLlmClient;

/** record → replay가 같은 답을 내고, 녹화가 없거나 숫자가 틀리면 템플릿으로 되돌아가는지(FR-09, NFR-01, NFR-03). */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class LlmRecordReplayTest {

    static final String Q = "다음 주에 엘리베이터 점검 있어?";
    static final String GOOD = "다음 주 12월 8일(화) 오전 10시부터 오후 3시까지 102동 승강기 2호기 점검이 있어요. 1호기는 정상 운행해요.";

    @Autowired DemoResetService reset;
    @Autowired ChatService chat;
    @Autowired LlmGateway llm;
    @Autowired LlmRecordingRepository recordings;
    @Autowired FakeLiveLlmClient fake;

    @BeforeEach
    void setUp() {
        reset.reset();
        recordings.deleteAll();
        fake.calls.set(0);
        fake.respond(r -> GOOD);
    }

    @AfterEach
    void tearDown() {
        llm.setMode(Mode.REPLAY);
        fake.respond(r -> "테스트 응답이에요.");
    }

    @Test
    void 녹화한_답을_재생하면_모델을_부르지_않고_같은_답이_나온다() {
        llm.setMode(Mode.RECORD);
        var recorded = chat.chat(null, 1L, Q);
        assertThat(recorded.answerSource()).isEqualTo(AnswerSource.LLM);
        assertThat(recorded.answer()).isEqualTo(GOOD);
        assertThat(recordings.count()).isEqualTo(1);
        assertThat(fake.calls.get()).isEqualTo(1);

        llm.setMode(Mode.REPLAY);
        var replayed = chat.chat(null, 1L, Q);
        assertThat(replayed.answer()).isEqualTo(GOOD);
        assertThat(replayed.llmNote()).contains("REPLAYED");
        assertThat(fake.calls.get()).isEqualTo(1);
    }

    @Test
    void 녹화_모드에서_같은_요청이_다시_오면_유료_호출을_한_번만_한다() {
        llm.setMode(Mode.RECORD);
        chat.chat(null, 1L, Q);
        var again = chat.chat(null, 1L, Q);
        assertThat(again.answer()).isEqualTo(GOOD);
        assertThat(fake.calls.get()).isEqualTo(1);
        assertThat(recordings.count()).isEqualTo(1);
    }

    @Test
    void 모델이_거절하면_대체_모델까지_거절해도_템플릿으로_답한다() {
        llm.setMode(Mode.LIVE);
        fake.respond(r -> {
            throw new com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException("모델이 응답을 거절했다(refusal, 대체 모델 포함)", null);
        });
        var r = chat.chat(null, 1L, Q);
        assertThat(r.answerSource()).isEqualTo(AnswerSource.TEMPLATE);
        assertThat(r.answer()).contains("2026년 12월 8일(화) 오전 10시 ~ 오후 3시");
        assertThat(r.llmNote()).contains("refusal");
    }

    @Test
    void 녹화가_없으면_템플릿으로_답한다() {
        llm.setMode(Mode.REPLAY);
        var r = chat.chat(null, 1L, Q);
        assertThat(r.answerSource()).isEqualTo(AnswerSource.TEMPLATE);
        assertThat(r.answer()).contains("2026년 12월 8일(화) 오전 10시 ~ 오후 3시");
        assertThat(r.llmNote()).contains("녹화된 응답이 없다");
    }

    @Test
    void LLM이_근거에_없는_숫자를_말하면_템플릿으로_대체한다() {
        llm.setMode(Mode.LIVE);
        fake.respond(r -> "12월 9일 오전 11시에 점검이 있어요.");
        var r = chat.chat(null, 1L, Q);
        assertThat(r.answerSource()).isEqualTo(AnswerSource.TEMPLATE);
        assertThat(r.numberCheck().passed()).isTrue();
        assertThat(r.llmNote()).contains("근거 없는 숫자");
    }

    @Test
    void 예약과_찾지_못함은_LLM을_거치지_않는다() {
        llm.setMode(Mode.LIVE);
        chat.chat(null, 1L, "토요일 오후 2시에 독서실 3시간 잡아줘");
        chat.chat(null, 1L, "수영장 운영 시간 알려줘");
        assertThat(fake.calls.get()).isZero();
    }

    @Test
    void 에너지_답변은_도구_숫자만_쓰면_LLM_문장을_채택한다() {
        llm.setMode(Mode.LIVE);
        fake.respond(r -> "이번 달 전기는 340kWh로, 지난달 240kWh보다 42% 많아요. 겨울철 전열 기구 사용이 원인일 수 있어요.");
        var r = chat.chat(null, 1L, "이번 달 전기 왜 많이 나왔어?");
        assertThat(r.answerSource()).isEqualTo(AnswerSource.LLM);
        assertThat(r.numberCheck().passed()).isTrue();
        assertThat(fake.calls.get()).isEqualTo(1);
    }

    @Test
    void 녹화본을_파일로_내보내고_다시_읽는다() throws Exception {
        llm.setMode(Mode.RECORD);
        chat.chat(null, 1L, Q);
        Path dir = Path.of("build/tmp/recordings-test");
        if (Files.isDirectory(dir)) {
            try (var old = Files.list(dir)) {
                for (Path p : old.toList()) {
                    Files.delete(p);
                }
            }
        }
        assertThat(llm.exportRecordingsTo(dir)).isEqualTo(1);
        try (var files = Files.list(dir)) {
            assertThat(files.filter(p -> p.toString().endsWith(".json")).count()).isEqualTo(1);
        }
        recordings.deleteAll();
        assertThat(llm.importRecordingsFrom(dir)).isEqualTo(1);
        llm.setMode(Mode.REPLAY);
        assertThat(chat.chat(null, 1L, Q).answer()).isEqualTo(GOOD);
    }
}
