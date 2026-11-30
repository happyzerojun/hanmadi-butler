package com.hanmadi.butler.core.assistant;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.llm.LlmClient;
import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException;
import com.hanmadi.butler.core.search.AnswerabilityGate.Verdict;
import com.hanmadi.butler.core.search.ScoredChunk;

/**
 * E10: 회색지대 질문만 모델에게 한 번 더 묻는다(과잉 거절 줄이기, 실험 계획 03 3절).
 * - 대상: 규칙 판정이 거절했지만 의미 유사도 ≥ minCosine이고 핵심어 포함률 ≥ minCoverage인 질문. 확실한 거절은 모델을 부르지 않는다.
 * - 모델은 답 문장을 쓰지 않는다. 상위 문단에서 답이 되는 줄 번호("P2:L3")나 NOT_FOUND만 낸다.
 * - 코드는 그 줄이 실제로 문단에 있고 비어 있지 않은지 확인한다. 모델 응답이 없거나(키 없음·녹화 없음·거절) 형식이 틀리면 거절을 유지한다.
 * 기본은 끔(app.search.gate.second-opinion.enabled=false). 12/2 키 수령 후 DEV로 재고 켤지 정한다.
 */
@Component
public class GrayZoneJudge {

    static final String SYSTEM = """
            너는 아파트 단지 문서 검사기다. 아래 문단만 근거로, 질문에 대한 답이 문단의 어느 한 줄에 직접 쓰여 있는지 판단한다.
            답이 되는 줄이 있으면 그 위치를 P문단번호:L줄번호 형식으로 한 줄만 쓴다(예: P2:L3).
            직접 쓰여 있지 않으면, 비슷한 내용만 있거나 추측이 필요하면 NOT_FOUND 한 단어만 쓴다. 다른 말은 쓰지 않는다.""";
    private static final Pattern REF = Pattern.compile("P(\\d+)\\s*:\\s*L(\\d+)");

    /** 모델이 고른 근거 위치. chunkIndex는 상위 문단 목록의 0부터 센 번호, line은 그 문단의 0부터 센 줄 번호. */
    public record Pick(int chunkIndex, int line) {
    }

    private final LlmClient llm;
    private final boolean enabled;
    private final double minCosine;
    private final double minCoverage;

    @Autowired
    public GrayZoneJudge(LlmGateway llm,
                         @Value("${app.search.gate.second-opinion.enabled:false}") boolean enabled,
                         @Value("${app.search.gate.second-opinion.min-cosine:0.80}") double minCosine,
                         @Value("${app.search.gate.second-opinion.min-coverage:0.25}") double minCoverage) {
        this(llm::complete, enabled, minCosine, minCoverage);
    }

    GrayZoneJudge(LlmClient llm, boolean enabled, double minCosine, double minCoverage) {
        this.llm = llm;
        this.enabled = enabled;
        this.minCosine = minCosine;
        this.minCoverage = minCoverage;
    }

    public boolean enabled() {
        return enabled;
    }

    /** 규칙 판정이 거절한 질문 중 모델에게 물을 대상인가. */
    public boolean isGray(Verdict v) {
        return enabled && !v.answerable() && v.topCosine() >= minCosine && v.coverage() >= minCoverage;
    }

    /** @return 모델이 고른, 실제로 존재하는 근거 줄. 없으면 null(거절 유지). */
    public Pick judge(String question, List<ScoredChunk> top) {
        if (top.isEmpty()) {
            return null;
        }
        String answer;
        try {
            answer = llm.complete(new LlmRequest("GATE2", SYSTEM, prompt(question, top))).text().strip();
        } catch (LlmUnavailableException e) {
            return null;
        }
        return parse(answer, top);
    }

    static String prompt(String question, List<ScoredChunk> top) {
        StringBuilder sb = new StringBuilder("질문: ").append(question).append("\n\n");
        for (int i = 0; i < top.size(); i++) {
            ScoredChunk c = top.get(i);
            sb.append("P").append(i + 1).append(" [").append(c.docTitle());
            if (c.section() != null) {
                sb.append(" · ").append(c.section());
            }
            sb.append("]\n");
            List<String> lines = c.text().lines().toList();
            for (int l = 0; l < lines.size(); l++) {
                sb.append("L").append(l + 1).append(": ").append(lines.get(l)).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    static Pick parse(String answer, List<ScoredChunk> top) {
        if (answer == null || answer.contains("NOT_FOUND")) {
            return null;
        }
        Matcher m = REF.matcher(answer);
        if (!m.find()) {
            return null;
        }
        int p = Integer.parseInt(m.group(1)) - 1;
        int l = Integer.parseInt(m.group(2)) - 1;
        if (p < 0 || p >= top.size()) {
            return null;
        }
        List<String> lines = top.get(p).text().lines().toList();
        if (l < 0 || l >= lines.size() || lines.get(l).isBlank()) {
            return null;
        }
        return new Pick(p, l);
    }
}
