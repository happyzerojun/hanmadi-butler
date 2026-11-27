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

    public record LlmResponse(String text, String model, Source source, String stopReason) {
    }

    @ConfigurationProperties(prefix = "app.llm")
    public record Props(Mode mode, String model, String effort, long maxTokens, String promptVersion,
                        String recordingsDir) {
        public Props {
            if (mode == null) mode = Mode.REPLAY;
            if (model == null || model.isBlank()) model = "claude-opus-5-5";
            if (effort == null || effort.isBlank()) effort = "low";
            if (maxTokens <= 0) maxTokens = 16000;
            if (promptVersion == null || promptVersion.isBlank()) promptVersion = "v1";
            if (recordingsDir == null || recordingsDir.isBlank()) recordingsDir = "seed/recordings";
        }
    }

    /** replay 모드에서 녹화본이 없거나, live 호출이 실패했을 때. 호출한 쪽은 템플릿 답변으로 대체한다. */
    public static class LlmUnavailableException extends RuntimeException {
        public LlmUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
