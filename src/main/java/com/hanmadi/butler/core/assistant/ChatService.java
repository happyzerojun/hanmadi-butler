package com.hanmadi.butler.core.assistant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.assistant.AssistantModels.ChatReply;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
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
 * 문장 다듬기는 AnswerComposer(LLM 유일 지점)가 맡고, 실패하면 템플릿 답변을 쓴다.
 * 트랜잭션: 검색·임베딩·모델 호출은 트랜잭션 밖에서 하고, 대화 기록(세션·질문·답·도구 로그)만 끝에서 한 번에 쓴다.
 * 도메인 처리기의 미리보기 저장은 자기 서비스 트랜잭션으로 먼저 커밋된다. 그 뒤 기록이 실패하면 PREVIEW 행이 남지만,
 * 승인에 필요한 id가 응답으로 나가지 않아 확정되지 않고 유효 시간이 지나면 끝난다.
 */
@Service
public class ChatService {

    public static final String OUT_OF_SCOPE_TEXT =
            "이 비서는 단지 공지·규약, 에너지 사용량, 독서실 예약, 하자보수 AS 접수를 도와드려요. 그 밖의 질문은 처리하지 않아요.";
    public static final long COMPLEX_ID = 1L;

    private final List<DomainHandler> handlers;
    private final DocsAnswerer docs;
    private final NumberGuard guard;
    private final AnswerComposer composer;
    private final ChatSessionRepository sessions;
    private final ChatMessageRepository messages;
    private final ToolCallLogRepository toolLogs;
    private final Clock clock;
    private final ObjectMapper om;
    private final TransactionTemplate tx;
    private final Set<String> outOfScopeWords;
    private final List<FollowUp> followUps;
    /** 세션별 대화 기억(데모용 메모리 저장, 최근 200개 세션만). */
    private final Map<Long, Map<String, Map<String, Object>>> memory = java.util.Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, Map<String, Map<String, Object>>> e) {
                    return size() > 200;
                }
            });

    public ChatService(List<DomainHandler> handlers, DocsAnswerer docs, NumberGuard guard, AnswerComposer composer,
                       ChatSessionRepository sessions, ChatMessageRepository messages, ToolCallLogRepository toolLogs,
                       Clock clock, ObjectMapper om, SeedProperties seed, List<FollowUp> followUps,
                       TransactionTemplate tx) {
        this.tx = tx;
        this.followUps = followUps;
        this.handlers = handlers.stream().sorted(Comparator.comparingInt(DomainHandler::order)).toList();
        this.docs = docs;
        this.guard = guard;
        this.composer = composer;
        this.sessions = sessions;
        this.messages = messages;
        this.toolLogs = toolLogs;
        this.clock = clock;
        this.om = om;
        this.outOfScopeWords = readWords(seed.dir().resolve("assistant/out_of_scope.txt"));
    }

    public ChatReply chat(Long sessionId, Long householdId, String question) {
        long t0 = System.nanoTime();
        LocalDateTime now = LocalDateTime.now(clock);
        ChatSession existing = sessionId == null ? null : sessions.findById(sessionId)
                .filter(s -> s.getHouseholdId().equals(householdId)).orElse(null);

        // 새 세션은 아직 id가 없다. 기록이 커밋된 뒤에 기억을 세션 id로 옮긴다.
        Map<String, Map<String, Object>> mem = existing == null ? new HashMap<>()
                : memory.computeIfAbsent(existing.getId(), k -> new HashMap<>());
        String effective = question;
        String followUpNote = null;
        for (FollowUp f : followUps) {
            Optional<String> rewritten = f.rewrite(question, mem.computeIfAbsent(f.name(), k -> new HashMap<>()));
            if (rewritten.isPresent()) {
                effective = rewritten.get();
                followUpNote = "앞 대화를 이어받아 \"" + effective + "\"(으)로 처리";
                break;
            }
        }
        HandlerResult r = route(effective, householdId);
        for (FollowUp f : followUps) {
            f.remember(effective, r, mem.computeIfAbsent(f.name(), k -> new HashMap<>()));
        }
        AnswerComposer.Composed c = composer.compose(effective, r);

        Saved saved = tx.execute(status -> {
            ChatSession session = existing != null ? existing : sessions.save(new ChatSession(householdId, now));
            messages.save(new ChatMessage(session, MessageRole.USER, question, null, false, null, now));
            ChatMessage answer = messages.save(new ChatMessage(session, MessageRole.ASSISTANT, c.answer(),
                    r.route().name(), r.notFound(), om.valueToTree(r.citations()), now));
            for (ToolCall tc : r.toolCalls()) {
                toolLogs.save(new ToolCallLog(answer, tc.name(), tc.args(), tc.result(), (int) tc.latencyMs(), now));
            }
            return new Saved(session.getId(), answer.getId());
        });
        if (existing == null) {
            memory.put(saved.sessionId(), mem);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        return new ChatReply(saved.sessionId(), saved.messageId(), r.route(), c.answer(), c.source(),
                r.notFound(), r.citations(), r.toolCalls(), r.card(), r.chart(), r.footer(), c.numberCheck(), r.gate(),
                ms, true, c.note(), followUpNote);
    }

    private record Saved(Long sessionId, Long messageId) {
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
                    null, null, true, docsResult.gate(), List.of(AssistantModels.Evidence.fixed(OUT_OF_SCOPE_TEXT)));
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
