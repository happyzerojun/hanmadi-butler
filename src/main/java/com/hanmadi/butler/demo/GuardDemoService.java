package com.hanmadi.butler.demo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hanmadi.butler.core.assistant.AnswerComposer;
import com.hanmadi.butler.core.assistant.AssistantModels.AnswerSource;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberCheck;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.core.llm.LlmClient;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.Source;

/**
 * 가로채기 시험 장면(영상). 모델이 근거에 없는 숫자를 말하면 NumberGuard가 막는다는 것을 실제 코드 경로로 보여 준다.
 * 1) 실제 에너지 처리기로 "이번 달 전기 왜 많이 나왔어?"의 결과(도구 값·근거·템플릿 초안)를 만든다.
 * 2) 운영 LLM 빈은 그대로 두고, 고정 문자열(일부러 틀린 52%)만 돌려주는 1회용 LlmClient를 만든다.
 * 3) 그 클라이언트로 실제 AnswerComposer.compose 경로를 태운다 → 숫자 검사 실패 → 템플릿 답으로 대체.
 * 실제 API를 부르지 않는다. 화면에는 "시험: 일부러 틀린 숫자를 넣은 모델 응답"이라고 밝힌다.
 * app.demo.enabled=true일 때만 등록한다.
 */
@Service
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class GuardDemoService {

    public static final String QUESTION = "이번 달 전기 왜 많이 나왔어?";
    public static final String WRONG_DRAFT = "전월보다 52% 늘었어요. 겨울철 전열 기구 사용이 원인일 수 있어요.";
    static final String NOTE = "시험: 일부러 틀린 숫자를 넣은 모델 응답(실제 API 호출 아님). 운영 LLM 설정은 바꾸지 않았다.";

    private final ChatService chat;
    private final AnswerComposer composer;

    public GuardDemoService(ChatService chat, AnswerComposer composer) {
        this.chat = chat;
        this.composer = composer;
    }

    public record GuardTest(String question, String draft, NumberCheck numberCheck, String finalAnswer,
                            NumberCheck finalCheck, AnswerSource source, String note, String guardNote,
                            HandlerResult handler) {
    }

    @Transactional(readOnly = true)
    public GuardTest run(Long householdId) {
        HandlerResult energy = chat.route(QUESTION, householdId);
        if (energy.route() != Route.ENERGY) {
            throw new IllegalStateException("에너지 처리기로 가지 않았다: " + energy.route());
        }
        LlmClient wrongOnce = req -> new LlmResponse(WRONG_DRAFT, "guard-test(고정 문자열)", Source.REPLAYED,
                "end_turn", 0, 0);
        AnswerComposer.Composed c = composer.compose(QUESTION, energy, wrongOnce);
        return new GuardTest(QUESTION, c.llmDraft(), c.llmCheck(), c.answer(), c.numberCheck(), c.source(), NOTE,
                c.note(), energy);
    }
}
