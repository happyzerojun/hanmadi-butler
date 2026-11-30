package com.hanmadi.butler.core.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.Mode;
import com.hanmadi.butler.core.llm.LlmModels.Props;

/** 거절 대비 설정이 요청 본문에 실제로 들어가는지(키 없이, 네트워크 없이) 확인한다. */
class AnthropicLlmClientTest {

    private static final LlmRequest REQ = new LlmRequest("DOCS", "system", "질문");

    private static Props props(String fallbacks) {
        return new Props(Mode.LIVE, "claude-opus-5-5", "low", 16000, "v1", "seed/recordings", 0, 0, fallbacks);
    }

    @Test
    void 기본값은_서버_대체_모델_default를_켠다() {
        var p = AnthropicLlmClient.params(props(null), REQ);
        assertThat(p.fallbacks()).isPresent();
        assertThat(p.fallbacks().get().isDefault()).isTrue();
        assertThat(p.betas().orElseThrow()).extracting(Object::toString).contains("server-side-fallback-2026-07-01");
        assertThat(p.model().asString()).isEqualTo("claude-opus-5-5");
    }

    @Test
    void off면_fallbacks를_보내지_않는다() {
        var p = AnthropicLlmClient.params(props("off"), REQ);
        assertThat(p.fallbacks()).isEmpty();
    }
}
