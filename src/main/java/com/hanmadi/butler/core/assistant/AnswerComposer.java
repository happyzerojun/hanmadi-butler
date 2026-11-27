package com.hanmadi.butler.core.assistant;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.AssistantModels.AnswerSource;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberCheck;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.llm.LlmClient;
import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException;

/**
 * LLM을 부르는 유일한 지점(설계 3장). 근거와 템플릿 초안만 주고 자연스러운 문장으로 다듬게 한다.
 * 예약 카드·찾지 못함·범위 밖은 LLM을 거치지 않는다(결과가 정해진 응답이라 다듬을 이유가 없고, 안전 문구를 바꾸지 않기 위해).
 * LLM 답에 근거에 없는 숫자가 있거나, 응답을 못 얻으면 템플릿으로 되돌린다. 그래서 키가 없어도, 녹화가 없어도 영상이 깨지지 않는다.
 */
@Component
public class AnswerComposer {

    static final String NOT_FOUND_TOKEN = "NOT_FOUND";

    static final String SYSTEM = """
            너는 가상 아파트 단지 '한울마을'의 생활 비서 '한마디집사'다. 입주민의 질문에 [근거]와 [초안]만 사용해 답한다.
            규칙:
            1. [근거]에 없는 사실, 날짜, 시각, 숫자, 원인을 만들지 않는다. 숫자는 [근거]에 적힌 그대로 쓴다.
            2. 원인은 단정하지 않는다. 근거 문서에 있는 내용만 "~일 수 있어요"처럼 가능성으로 말한다.
            3. "~요" 체 존댓말로 2~3문장, 200자 이내로 답한다. 마크다운, 목록 기호, 따옴표 인용을 쓰지 않는다.
            4. 출처는 화면이 따로 보여 주므로 문서 번호나 문서 제목을 답에 적지 않는다.
            5. [근거]로 질문에 답할 수 없으면 다른 말 없이 NOT_FOUND 한 단어만 출력한다.
            """;

    private final LlmGateway llm;
    private final NumberGuard guard;

    public AnswerComposer(LlmGateway llm, NumberGuard guard) {
        this.llm = llm;
        this.guard = guard;
    }

    /**
     * @param numberCheck 최종 답의 검사 결과
     * @param llmCheck    LLM이 쓴 초안의 검사 결과(LLM 문장이 없었으면 null). 템플릿으로 대체한 이유를 화면에 보여 줄 때 쓴다.
     */
    public record Composed(String answer, AnswerSource source, NumberCheck numberCheck, String note,
                           long inputTokens, long outputTokens, String llmDraft, NumberCheck llmCheck) {
        Composed(String answer, AnswerSource source, NumberCheck numberCheck, String note, long inputTokens,
                 long outputTokens) {
            this(answer, source, numberCheck, note, inputTokens, outputTokens, null, null);
        }
    }

    public Composed compose(String question, HandlerResult r) {
        return compose(question, r, llm::complete);
    }

    /**
     * 같은 경로를 다른 LlmClient로 태운다. 운영 경로는 LlmGateway(live/record/replay)를 쓰고,
     * 가로채기 시험 장면(GuardDemoService)은 일부러 틀린 숫자를 돌려주는 1회용 클라이언트를 넘긴다.
     */
    public Composed compose(String question, HandlerResult r, LlmClient client) {
        // 근거 = 처리기가 준 원문(도구 결과·인용 문단·질문) + 코드가 그 값으로 만든 초안
        List<Evidence> evidence = new ArrayList<>(r.evidence());
        evidence.add(Evidence.draft(r.answer()));
        NumberCheck templateCheck = guard.check(r.answer(), evidence);
        boolean polish = !r.notFound() && (r.route() == Route.DOCS || r.route() == Route.ENERGY);
        if (!polish) {
            return new Composed(r.answer(), AnswerSource.TEMPLATE, templateCheck, "고정 응답(LLM 미사용)", 0, 0);
        }
        LlmRequest req = new LlmRequest(r.route().name(), SYSTEM, userPrompt(question, r));
        LlmResponse res;
        try {
            res = client.complete(req);
        } catch (LlmUnavailableException e) {
            return new Composed(r.answer(), AnswerSource.TEMPLATE, templateCheck, "LLM 응답 없음 → 템플릿: " + e.getMessage(), 0, 0);
        }
        String text = res.text().strip();
        if (text.isEmpty() || text.contains(NOT_FOUND_TOKEN)) {
            return new Composed(r.answer(), AnswerSource.TEMPLATE, templateCheck,
                    "LLM이 근거 부족이라고 답함 → 근거 판정을 믿고 템플릿 사용", res.inputTokens(), res.outputTokens());
        }
        NumberCheck check = guard.check(text, evidence);
        if (!check.passed()) {
            return new Composed(r.answer(), AnswerSource.TEMPLATE, templateCheck,
                    "LLM 답에 근거 없는 숫자 " + check.mismatches() + " → 템플릿으로 대체", res.inputTokens(),
                    res.outputTokens(), text, check);
        }
        return new Composed(text, AnswerSource.LLM, check,
                "LLM(" + res.source() + ", " + res.model() + ", 입력 " + res.inputTokens() + "·출력 " + res.outputTokens()
                        + " 토큰)", res.inputTokens(), res.outputTokens(), text, check);
    }

    static String userPrompt(String question, HandlerResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append("[질문]\n").append(question).append("\n\n[근거]\n");
        if (r.route() == Route.ENERGY && r.toolCalls() != null && !r.toolCalls().isEmpty()) {
            sb.append("- 도구 get_energy_usage 결과(이 숫자만 사용): ").append(r.toolCalls().get(0).result()).append('\n');
        }
        r.citations().forEach(c -> sb.append("- ").append(c.docTitle())
                .append(c.section() == null ? "" : " · " + c.section()).append(":\n").append(c.text()).append('\n'));
        sb.append("\n[초안]\n").append(r.answer());
        return sb.toString();
    }
}
