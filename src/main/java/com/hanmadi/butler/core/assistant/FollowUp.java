package com.hanmadi.butler.core.assistant;

import java.util.Map;
import java.util.Optional;

import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;

/**
 * 이어서 말하기. "그럼 4시간으로 해줘", "가스는?"처럼 앞 대화에 기대는 짧은 말을 완전한 질문으로 바꾼다.
 * 도메인이 구현한다(무엇을 기억할지는 도메인 지식이라서). 바꾼 질문은 화면에 그대로 보여 준다(숨기지 않는다).
 */
public interface FollowUp {

    /** 기억 칸 이름(세션마다 따로 저장). */
    String name();

    /** 앞 대화를 이어받아야 하는 말이면 완전한 질문을 돌려준다. */
    Optional<String> rewrite(String question, Map<String, Object> memory);

    /** 처리한 질문에서 다음 턴에 쓸 값을 기억한다. */
    void remember(String effectiveQuestion, HandlerResult result, Map<String, Object> memory);
}
