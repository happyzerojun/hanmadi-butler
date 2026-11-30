package com.hanmadi.butler.core.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** LLM 어댑터 입출력과 설정(설계 5.3, FR-09). */
public final class LlmModels {

    private LlmModels() {
    }

    public enum Mode { LIVE, RECORD, REPLAY }

    public enum Source { LIVE, RECORDED, REPLAYED }

    /** 한 번의 LLM 호출. scenarioKey는 녹화본을 사람이 알아보게 붙이는 라벨이다(예: DOCS, ENERGY). */
    public record LlmRequest(String scenarioKey, String system, String user) {
    }

    /** inputTokens·outputTokens는 API가 알려 준 실제 사용량(재생 시에는 녹화 당시 값). 템플릿이면 0. */
    public record LlmResponse(String text, String model, Source source, String stopReason, long inputTokens,
                              long outputTokens) {
    }

    @ConfigurationProperties(prefix = "app.llm")
    public record Props(Mode mode, String model, String effort, long maxTokens, String promptVersion,
                        String recordingsDir, double priceInputPerMtok, double priceOutputPerMtok,
                        String fallbacks) {
        public Props {
            // 안전 분류기 거절(stop_reason=refusal) 대비. default = 서버가 거절 종류에 맞는 대체 모델로 다시 돌린다. off = 끔.
            if (fallbacks == null || fallbacks.isBlank()) fallbacks = "default";
            if (mode == null) mode = Mode.REPLAY;
            if (model == null || model.isBlank()) model = "claude-opus-5-5";
            if (effort == null || effort.isBlank()) effort = "low";
            if (maxTokens <= 0) maxTokens = 16000;
            if (promptVersion == null || promptVersion.isBlank()) promptVersion = "v1";
            if (recordingsDir == null || recordingsDir.isBlank()) recordingsDir = "seed/recordings";
            // claude-opus-5-5 공시 단가(USD/백만 토큰, 2026-11 기준). 모델을 바꾸면 설정도 바꾼다.
            if (priceInputPerMtok <= 0) priceInputPerMtok = 4.0;
            if (priceOutputPerMtok <= 0) priceOutputPerMtok = 20.0;
        }
    }

    /** 추정 비용(USD). */
    public static double costUsd(Props p, long inputTokens, long outputTokens) {
        return inputTokens / 1_000_000.0 * p.priceInputPerMtok() + outputTokens / 1_000_000.0 * p.priceOutputPerMtok();
    }

    /** replay 모드에서 녹화본이 없거나, live 호출이 실패했을 때. 호출한 쪽은 템플릿 답변으로 대체한다. */
    public static class LlmUnavailableException extends RuntimeException {
        public LlmUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
