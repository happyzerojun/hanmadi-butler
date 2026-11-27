package com.hanmadi.butler.core.assistant;

import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;

/**
 * 도메인(에너지·예약 등)이 구현해 등록하는 질문 처리기. 코어는 도메인을 모르고 이 인터페이스만 본다(설계 3장).
 * 주제가 바뀌면 이 구현만 갈아 끼운다.
 */
public interface DomainHandler {

    /** 낮을수록 먼저 검사한다. */
    int order();

    /** 이 처리기가 맡을 질문인가(규칙 기반 라우팅). */
    boolean matches(String question);

    HandlerResult handle(String question, Long householdId);
}
