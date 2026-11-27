package com.hanmadi.butler.api;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.core.llm.LlmModels.Mode;

/** LLM 모드 조회·변경(live·record·replay)과 녹화본 내보내기(설계 6장). */
@RestController
@RequestMapping("/api/llm")
public class LlmController {

    private final LlmGateway llm;

    public LlmController(LlmGateway llm) {
        this.llm = llm;
    }

    public record ModeRequest(Mode mode) {
    }

    @GetMapping("/mode")
    public Map<String, Object> mode() {
        return Map.of("mode", llm.mode(), "liveAvailable", llm.liveAvailable());
    }

    @PostMapping("/mode")
    public Map<String, Object> setMode(@RequestBody ModeRequest req) {
        llm.setMode(req.mode());
        return mode();
    }

    /** DB의 녹화본을 seed/recordings/*.json으로 내보낸다(커밋해서 현장 노트북에서도 같은 답을 재생). */
    @PostMapping("/recordings/export")
    public Map<String, Object> export() {
        return Map.of("exported", llm.exportRecordings());
    }
}
