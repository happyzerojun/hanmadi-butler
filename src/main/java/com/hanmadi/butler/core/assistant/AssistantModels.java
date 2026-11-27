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

    /**
     * 숫자 검사 결과(NFR-03). mismatches는 근거에 없는 숫자. matches는 답에 나온 숫자마다 어느 근거에서 왔는지
     * (화면의 출처 칩). 기존 두 필드는 그대로 둔다.
     */
    public record NumberCheck(boolean passed, List<String> mismatches, List<NumberMatch> matches) {
        public NumberCheck(boolean passed, List<String> mismatches) {
            this(passed, mismatches, List.of());
        }
    }

    /**
     * 답 속 숫자(또는 사실) 하나의 검사 결과. token은 답에 쓰인 그대로(예: "340kWh", "수요일"), sourceLabel은 그 값을
     * 허용한 근거(예: "get_energy_usage · 2026-11 electricity_kwh", "공지 06 · 일시"), 불일치면 null.
     * kind는 "숫자"·"요일"·"시설"(동·호기는 단위가 붙은 숫자라 "숫자").
     */
    public record NumberMatch(String token, boolean ok, String sourceLabel, String kind) {
        public NumberMatch(String token, boolean ok, String sourceLabel) {
            this(token, ok, sourceLabel, "숫자");
        }
    }

    /**
     * 숫자 검사의 근거 한 조각. 같은 숫자가 여러 근거에 있으면 kind 순서(도구 > 인용 > 질문 > 초안)로 출처를 고른다.
     */
    public record Evidence(Kind kind, String label, String text) {

        public enum Kind { TOOL, CITATION, QUESTION, DRAFT }

        public static Evidence tool(String label, String text) {
            return new Evidence(Kind.TOOL, label, text);
        }

        public static Evidence question(String question) {
            return new Evidence(Kind.QUESTION, "질문", question);
        }

        public static Evidence draft(String draft) {
            return new Evidence(Kind.DRAFT, "초안(코드)", draft);
        }

        /** 찾지 못함·범위 밖처럼 코드에 고정된 안내 문구. */
        public static Evidence fixed(String text) {
            return new Evidence(Kind.DRAFT, "고정 안내(코드)", text);
        }

        /** 인용 문단을 줄마다 나눈다. 라벨은 "공지 06 · 일시"처럼 문서 종류·번호·그 줄의 항목명. */
        public static List<Evidence> citation(Citation c) {
            String kind = c.docTitle() != null && c.docTitle().startsWith("[공지]") ? "공지" : "문서";
            List<Evidence> out = new java.util.ArrayList<>();
            for (String line : c.text().split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                out.add(new Evidence(Kind.CITATION, kind + " " + c.docNo() + " · " + lineKey(line, c), line));
            }
            // 제목·섹션에만 있는 숫자(예: "제12조")도 인용으로 인정한다.
            out.add(new Evidence(Kind.CITATION, kind + " " + c.docNo() + " · 제목",
                    c.docTitle() + " " + (c.section() == null ? "" : c.section())));
            return out;
        }

        private static final java.util.regex.Pattern ITEM =
                java.util.regex.Pattern.compile("^\\s*(?:[-*]|\\d+\\.)?\\s*([^:：]{1,14})[:：]");
        private static final java.util.regex.Pattern ARTICLE =
                java.util.regex.Pattern.compile("^\\s*(제\\d+조(?:\\([^)]{1,12}\\))?)");

        static String lineKey(String line, Citation c) {
            var a = ARTICLE.matcher(line);
            if (a.find()) {
                return a.group(1);
            }
            var m = ITEM.matcher(line);
            if (m.find()) {
                return m.group(1).strip();
            }
            if (c.section() != null && !c.section().isBlank()) {
                return c.section();
            }
            return "본문";
        }
    }

    /**
     * 도메인 처리기가 돌려주는 결과. answer는 근거만으로 만든 템플릿 답변이다(키가 없어도 동작).
     * evidence는 NumberGuard가 허용할 숫자의 출처(도구 결과, 인용 문단, 질문)와 그 라벨.
     */
    public record HandlerResult(Route route, String answer, List<Citation> citations, List<ToolCall> toolCalls,
                                Object card, Object chart, String footer, boolean notFound, JsonNode gate,
                                List<Evidence> evidence) {
    }

    /** POST /api/chat 응답. */
    public record ChatReply(Long sessionId, Long messageId, Route route, String answer, AnswerSource answerSource,
                            boolean notFound, List<Citation> citations, List<ToolCall> toolCalls, Object card,
                            Object chart, String footer, NumberCheck numberCheck, JsonNode gate, long elapsedMs,
                            boolean virtualData, String llmNote, String followUp) {
    }
}
