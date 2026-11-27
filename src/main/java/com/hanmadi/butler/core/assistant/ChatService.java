package com.hanmadi.butler.core.assistant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.assistant.AssistantModels.AnswerSource;
import com.hanmadi.butler.core.assistant.AssistantModels.ChatReply;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberCheck;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.AssistantModels.ToolCall;
import com.hanmadi.butler.core.conversation.ChatMessage;
import com.hanmadi.butler.core.conversation.ChatMessageRepository;
import com.hanmadi.butler.core.conversation.ChatSession;
import com.hanmadi.butler.core.conversation.ChatSessionRepository;
import com.hanmadi.butler.core.conversation.MessageRole;
import com.hanmadi.butler.core.conversation.ToolCallLog;
import com.hanmadi.butler.core.conversation.ToolCallLogRepository;

/**
 * 대화 한 턴(FR-08, 설계 5.1). 흐름은 코드가 정한다: 범위 밖 → 도메인 처리기(예약·에너지) → 문서 질의.
 * 답변 숫자는 NumberGuard로 검사하고, 기록은 대화·도구 호출 로그로 남긴다.
 * LLM 문장 다듬기는 AnswerComposer 단계에서 붙는다. 지금은 템플릿 답변만 쓴다.
 */
@Service
public class ChatService {

    public static final String OUT_OF_SCOPE_TEXT =
            "이 비서는 단지 공지·규약, 에너지 사용량, 독서실 예약을 도와드려요. 그 밖의 질문은 처리하지 않아요.";
    public static final long COMPLEX_ID = 1L;

    private final List<DomainHandler> handlers;
    private final DocsAnswerer docs;
    private final NumberGuard guard;
    private final ChatSessionRepository sessions;
    private final ChatMessageRepository messages;
    private final ToolCallLogRepository toolLogs;
    private final Clock clock;
    private final ObjectMapper om;
    private final Set<String> outOfScopeWords;

    public ChatService(List<DomainHandler> handlers, DocsAnswerer docs, NumberGuard guard,
                       ChatSessionRepository sessions, ChatMessageRepository messages, ToolCallLogRepository toolLogs,
                       Clock clock, ObjectMapper om, SeedProperties seed) {
        this.handlers = handlers.stream().sorted(Comparator.comparingInt(DomainHandler::order)).toList();
        this.docs = docs;
        this.guard = guard;
        this.sessions = sessions;
        this.messages = messages;
        this.toolLogs = toolLogs;
        this.clock = clock;
        this.om = om;
        this.outOfScopeWords = readWords(seed.dir().resolve("assistant/out_of_scope.txt"));
    }

    @Transactional
    public ChatReply chat(Long sessionId, Long householdId, String question) {
        long t0 = System.nanoTime();
        LocalDateTime now = LocalDateTime.now(clock);
        ChatSession session = sessionId == null ? null : sessions.findById(sessionId)
                .filter(s -> s.getHouseholdId().equals(householdId)).orElse(null);
        if (session == null) {
            session = sessions.save(new ChatSession(householdId, now));
        }
        messages.save(new ChatMessage(session, MessageRole.USER, question, null, false, null, now));

        HandlerResult r = route(question, householdId);
        NumberCheck check = guard.check(r.answer(), r.evidence());

        ChatMessage saved = messages.save(new ChatMessage(session, MessageRole.ASSISTANT, r.answer(),
                r.route().name(), r.notFound(), om.valueToTree(r.citations()), now));
        for (ToolCall tc : r.toolCalls()) {
            toolLogs.save(new ToolCallLog(saved, tc.name(), tc.args(), tc.result(), (int) tc.latencyMs(), now));
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        return new ChatReply(session.getId(), saved.getId(), r.route(), r.answer(), AnswerSource.TEMPLATE,
                r.notFound(), r.citations(), r.toolCalls(), r.card(), r.chart(), r.footer(), check, r.gate(), ms,
                true);
    }

    /** 라우팅만(평가 러너도 쓴다). */
    public HandlerResult route(String question, Long householdId) {
        for (DomainHandler h : handlers) {
            if (h.matches(question)) {
                return h.handle(question, householdId);
            }
        }
        HandlerResult docsResult = docs.answer(COMPLEX_ID, question);
        if (docsResult.notFound() && isOutOfScope(question)) {
            return new HandlerResult(Route.OUT_OF_SCOPE, OUT_OF_SCOPE_TEXT, List.of(), docsResult.toolCalls(), null,
                    null, null, true, docsResult.gate(), List.of());
        }
        return docsResult;
    }

    boolean isOutOfScope(String question) {
        return outOfScopeWords.stream().anyMatch(question::contains);
    }

    private static Set<String> readWords(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream().map(String::strip)
                    .filter(l -> !l.isEmpty() && !l.startsWith("#")).collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException("범위 밖 단어 목록을 읽지 못했다: " + file, e);
        }
    }
}
