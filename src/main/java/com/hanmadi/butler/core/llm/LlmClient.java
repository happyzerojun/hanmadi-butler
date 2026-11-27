package com.hanmadi.butler.core.llm;

import com.hanmadi.butler.core.llm.LlmModels.LlmRequest;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;

/**
 * LLM 호출은 항상 이 어댑터 뒤에 둔다(개발 규칙 1). 구현: live(Anthropic API), record(live + 녹화), replay(녹화본 재생).
 * 라우터·도구·UI는 이 인터페이스만 본다.
 */
public interface LlmClient {

    /** @throws LlmModels.LlmUnavailableException 응답을 얻을 수 없을 때(키 없음, 녹화본 없음, API 오류) */
    LlmResponse complete(LlmRequest request);
}
