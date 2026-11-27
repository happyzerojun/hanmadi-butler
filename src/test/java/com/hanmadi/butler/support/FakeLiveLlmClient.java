package com.hanmadi.butler.support;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.llm.LiveLlmClient;
import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.Source;

/**
 * 테스트용 가짜 live 클라이언트(키 없이 record/replay 흐름을 검증). 기본 모드가 replay라 다른 테스트에는 영향이 없다.
 */
@Component
public class FakeLiveLlmClient implements LiveLlmClient {

    public final AtomicInteger calls = new AtomicInteger();
    private volatile Function<LlmRequest, String> responder = r -> "테스트 응답이에요.";

    public void respond(Function<LlmRequest, String> f) {
        this.responder = f;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        calls.incrementAndGet();
        return new LlmResponse(responder.apply(request), "fake-model", Source.LIVE, "end_turn", 1000, 100);
    }
}
