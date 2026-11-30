package com.hanmadi.butler.core.llm;

import java.util.stream.Collectors;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaFallbacksParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException;
import com.hanmadi.butler.core.llm.LlmModels.Props;
import com.hanmadi.butler.core.llm.LlmModels.Source;

/**
 * live 모드: 공식 Anthropic Java SDK로 Messages API를 부른다. 키는 환경변수(또는 .env의) ANTHROPIC_API_KEY에서만 읽는다.
 * Claude Opus 5.5는 thinking이 항상 켜져 있고 temperature를 받지 않으므로, 깊이는 effort로만 조절한다.
 *
 * 거절 대비(fallback): 안전 분류기가 요청을 거절하면 HTTP 200에 stop_reason=refusal이 온다. 기본값(app.llm.fallbacks=default)은
 * 서버 쪽 fallbacks="default"(베타 server-side-fallback-2026-07-01)로 거절 종류에 맞는 대체 모델이 같은 요청을 다시 처리한다.
 * 그래도 거절이면(대체 모델까지 거절) LlmUnavailableException → 호출한 쪽이 템플릿 답변으로 대체한다. 어느 경우든 화면에 빈 답은 없다.
 */
public class AnthropicLlmClient implements LiveLlmClient {

    private final AnthropicClient client;
    private final Props props;

    public AnthropicLlmClient(Props props, String apiKey) {
        this.client = AnthropicOkHttpClient.builder().apiKey(apiKey).build();
        this.props = props;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        try {
            BetaMessage m = client.beta().messages().create(params(props, request));
            String stop = m.stopReason().map(Object::toString).orElse("unknown");
            if ("refusal".equals(stop)) {
                throw new LlmUnavailableException("모델이 응답을 거절했다(refusal, 대체 모델 포함)", null);
            }
            String text = m.content().stream()
                    .flatMap(c -> c.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining())
                    .strip();
            // 대체 모델이 답했으면 실제로 답한 모델 이름이 남는다(녹화본·평가표에서 구분).
            return new LlmResponse(text, m.model().asString(), Source.LIVE, stop, m.usage().inputTokens(),
                    m.usage().outputTokens());
        } catch (AnthropicException e) {
            throw new LlmUnavailableException("Claude API 호출 실패: " + e.getMessage(), e);
        }
    }

    /** 요청 본문(테스트에서 fallbacks 설정을 확인한다). */
    static MessageCreateParams params(Props props, LlmRequest request) {
        MessageCreateParams.Builder b = MessageCreateParams.builder()
                .model(props.model())
                .maxTokens(props.maxTokens())
                .system(request.system())
                .outputConfig(BetaOutputConfig.builder().effort(effort(props.effort())).build())
                .addUserMessage(request.user());
        if (fallbacksOn(props)) {
            b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacks(BetaFallbacksParam.ofDefault());
        }
        return b.build();
    }

    static boolean fallbacksOn(Props props) {
        return !"off".equalsIgnoreCase(props.fallbacks());
    }

    static BetaOutputConfig.Effort effort(String value) {
        return switch (value.toLowerCase()) {
            case "medium" -> BetaOutputConfig.Effort.MEDIUM;
            case "high" -> BetaOutputConfig.Effort.HIGH;
            case "xhigh" -> BetaOutputConfig.Effort.XHIGH;
            case "max" -> BetaOutputConfig.Effort.MAX;
            default -> BetaOutputConfig.Effort.LOW;
        };
    }
}
