package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.hanmadi.butler.core.assistant.AssistantModels.AnswerSource;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.core.conversation.ChatMessageRepository;
import com.hanmadi.butler.core.conversation.ChatSessionRepository;
import com.hanmadi.butler.core.conversation.ToolCallLogRepository;
import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.core.llm.LlmModels.Mode;
import com.hanmadi.butler.core.llm.LlmRecordingRepository;
import com.hanmadi.butler.core.search.E5Embedder;
import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.support.FakeLiveLlmClient;
import com.zaxxer.hikari.HikariDataSource;

/** 대화 한 턴의 트랜잭션 경계: 느린 작업 중에는 커넥션을 잡지 않고, 대화 기록은 한 번에 남거나 하나도 남지 않는다. */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class ChatTransactionTest {

    static final String Q = "비닐은 무슨 요일에 버려?";

    @Autowired DemoResetService demo;
    @Autowired ChatService chat;
    @Autowired LlmGateway llm;
    @Autowired FakeLiveLlmClient fake;
    @Autowired DataSource dataSource;
    @Autowired ChatSessionRepository sessions;
    @Autowired ChatMessageRepository messages;
    @Autowired LlmRecordingRepository recordings;
    @MockitoSpyBean ToolCallLogRepository toolLogs;
    @MockitoSpyBean E5Embedder embedder;

    @BeforeEach
    void setUp() {
        demo.reset();
        recordings.deleteAll();
    }

    @AfterEach
    void tearDown() {
        llm.setMode(Mode.REPLAY);
        fake.respond(r -> "테스트 응답이에요.");
        reset(toolLogs);
    }

    @Test
    void 모델을_기다리는_동안_DB_커넥션을_잡지_않는다() {
        var pool = ((HikariDataSource) dataSource).getHikariPoolMXBean();
        var activeDuringCall = new AtomicInteger(-1);
        fake.respond(r -> {
            activeDuringCall.set(pool.getActiveConnections());
            return "비닐은 수요일에 버려요.";
        });
        for (Mode mode : new Mode[] {Mode.LIVE, Mode.RECORD}) {
            llm.setMode(mode);
            activeDuringCall.set(-1);

            var reply = chat.chat(null, 1L, Q);

            assertThat(reply.answerSource()).as(mode.name()).isEqualTo(AnswerSource.LLM);
            assertThat(activeDuringCall.get()).as(mode.name()).isZero();
        }
        assertThat(recordings.count()).isEqualTo(1);
    }

    @Test
    void 기록_중_실패하면_세션과_메시지가_하나도_남지_않는다() {
        long s = sessions.count();
        long m = messages.count();
        doThrow(new IllegalStateException("저장 실패")).when(toolLogs).save(any());

        assertThatThrownBy(() -> chat.chat(null, 1L, Q)).hasMessageContaining("저장 실패");

        assertThat(sessions.count()).isEqualTo(s);
        assertThat(messages.count()).isEqualTo(m);
    }

    @Test
    void 문서_질문의_질문_임베딩은_한_번만_계산한다() {
        assumeTrue(embedder.available(), "임베딩 모델 없음: ./gradlew downloadModel");
        org.mockito.Mockito.clearInvocations(embedder);

        assertThat(chat.chat(null, 1L, Q).citations()).isNotEmpty();

        verify(embedder, times(1)).embedQuery(anyString());
    }
}
