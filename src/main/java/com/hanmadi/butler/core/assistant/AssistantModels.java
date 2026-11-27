package com.hanmadi.butler.core.assistant;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/** 대화 한 턴의 입출력 모델. 화면(채팅·근거·"AI가 한 일" 패널)이 이 구조를 그대로 그린다. */
public final class AssistantModels {

    private AssistantModels() {
    }

    public enum Route { DOCS, ENERGY, RESERVATION, DEFECT, OUT_OF_SCOPE }

    public enum AnswerSource { TEMPLATE, LLM }

    /** 어떤 도구를 어떤 인자로 불러 무엇을 받았는지. */
    public record ToolCall(String name, JsonNode args, JsonNode result, long latencyMs) {
    }

    /** 근거 문단. highlightLine은 형광펜 줄 번호(없으면 -1). */
    public record Citation(String docNo, String docTitle, String section, String text, int highlightLine,
                           double score) {
    }

    /** 숫자 검사 결과(NFR-03). mismatches는 근거에 없는 숫자. */
    public record NumberCheck(boolean passed, List<String> mismatches) {
    }

    /**
     * 도메인 처리기가 돌려주는 결과. answer는 근거만으로 만든 템플릿 답변이다(키가 없어도 동작).
     * evidence는 NumberGuard가 허용할 숫자의 출처 텍스트(도구 결과, 인용 문단 등).
     */
    public record HandlerResult(Route route, String answer, List<Citation> citations, List<ToolCall> toolCalls,
                                Object card, Object chart, String footer, boolean notFound, JsonNode gate,
                                List<String> evidence) {
    }

    /** POST /api/chat 응답. */
    public record ChatReply(Long sessionId, Long messageId, Route route, String answer, AnswerSource answerSource,
                            boolean notFound, List<Citation> citations, List<ToolCall> toolCalls, Object card,
                            Object chart, String footer, NumberCheck numberCheck, JsonNode gate, long elapsedMs,
                            boolean virtualData, String llmNote, String followUp) {
    }
}
