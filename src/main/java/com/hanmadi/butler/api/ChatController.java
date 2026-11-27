package com.hanmadi.butler.api;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.core.assistant.AssistantModels.ChatReply;
import com.hanmadi.butler.core.assistant.ChatService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 질문 한 턴(POST /api/chat, 설계 6장). */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chat;

    public ChatController(ChatService chat) {
        this.chat = chat;
    }

    public record ChatRequest(Long sessionId, @NotBlank @Size(max = 500) String message) {
    }

    @PostMapping
    public ChatReply chat(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                          @Valid @RequestBody ChatRequest req) {
        return chat.chat(req.sessionId(), householdId, req.message().strip());
    }
}
