package com.hanmadi.butler.core.llm;

/** 실제로 모델을 부르는 클라이언트 표시(Anthropic 구현, 테스트용 가짜 구현). LlmGateway가 이것을 감싼다. */
public interface LiveLlmClient extends LlmClient {
}
