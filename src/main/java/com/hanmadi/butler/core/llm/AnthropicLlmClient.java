package com.hanmadi.butler.core.llm;

import java.util.stream.Collectors;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException;
import com.hanmadi.butler.core.llm.LlmModels.Props;
import com.hanmadi.butler.core.llm.LlmModels.Source;

/**
 * live 모드: 공식 Anthropic Java SDK로 Messages API를 부른다. 키는 환경변수(또는 .env의) ANTHROPIC_API_KEY에서만 읽는다.
 * Claude Opus 5.5는 thinking이 항상 켜져 있고 temperature를 받지 않으므로, 깊이는 effort로만 조절한다.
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
        MessageCreateParams params = MessageCreateParams.builder()
                .model(props.model())
                .maxTokens(props.maxTokens())
                .system(request.system())
                .outputConfig(OutputConfig.builder().effort(effort(props.effort())).build())
                .addUserMessage(request.user())
                .build();
        try {
            Message m = client.messages().create(params);
            String stop = m.stopReason().map(Object::toString).orElse("unknown");
            if ("refusal".equals(stop)) {
                throw new LlmUnavailableException("모델이 응답을 거절했다(refusal)", null);
            }
            String text = m.content().stream()
                    .flatMap(b -> b.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining())
                    .strip();
            return new LlmResponse(text, props.model(), Source.LIVE, stop, m.usage().inputTokens(),
                    m.usage().outputTokens());
        } catch (AnthropicException e) {
            throw new LlmUnavailableException("Claude API 호출 실패: " + e.getMessage(), e);
        }
    }

    static OutputConfig.Effort effort(String value) {
        return switch (value.toLowerCase()) {
            case "medium" -> OutputConfig.Effort.MEDIUM;
            case "high" -> OutputConfig.Effort.HIGH;
            case "xhigh" -> OutputConfig.Effort.XHIGH;
            case "max" -> OutputConfig.Effort.MAX;
            default -> OutputConfig.Effort.LOW;
        };
    }
}
