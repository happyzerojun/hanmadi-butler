package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.core.conversation.ChatMessage;
import com.hanmadi.butler.core.conversation.ChatSession;
import com.hanmadi.butler.core.conversation.MessageRole;
import com.hanmadi.butler.core.ingest.Doc;
import com.hanmadi.butler.core.ingest.DocChunk;
import com.hanmadi.butler.core.ingest.DocType;
import com.hanmadi.butler.domain.complex.Complex;
import com.hanmadi.butler.domain.complex.Household;
import com.hanmadi.butler.domain.reservation.Facility;
import com.hanmadi.butler.domain.reservation.FacilitySeat;
import com.hanmadi.butler.domain.reservation.Reservation;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

/**
 * Flyway V1 스키마와 JPA 엔티티가 맞는지(ddl-auto=validate로 기동 성공),
 * 그리고 DB 제약(EXCLUDE, vector, jsonb)이 설계대로 동작하는지 확인한다.
 */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
@Transactional
class SchemaIntegrationTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 30, 10, 0);
    static final LocalDateTime SAT_14 = LocalDateTime.of(2026, 12, 5, 14, 0);

    @Autowired EntityManager em;
    @Autowired Clock clock;
    @Autowired ObjectMapper objectMapper;

    Complex complex;
    Household h1203;
    Household h1204;
    Facility readingRoom;
    FacilitySeat seat1;
    FacilitySeat seat2;

    @BeforeEach
    void setUp() {
        complex = persist(new Complex("한울마을(가상)", 400));
        h1203 = persist(new Household(complex, "101", "1203", new BigDecimal("84.00"), "84"));
        h1204 = persist(new Household(complex, "101", "1204", new BigDecimal("84.00"), "84"));
        readingRoom = persist(Facility.hourly(complex, "독서실", LocalTime.of(6, 0), LocalTime.of(23, 0), 20, 4, 8, 14));
        seat1 = persist(new FacilitySeat(readingRoom, 1));
        seat2 = persist(new FacilitySeat(readingRoom, 2));
        em.flush();
    }

    @Test
    void 데모_기준_시각은_2026_11_30_10시로_고정된다() {
        assertThat(LocalDateTime.now(clock)).isEqualTo(NOW);
    }

    @Test
    void 미리보기끼리는_시간이_겹쳐도_저장된다() {
        persist(preview(h1203, SAT_14, 3));
        persist(preview(h1204, SAT_14, 3));
        em.flush();
    }

    @Test
    void 같은_좌석의_확정_예약이_겹치면_DB가_거부한다() {
        Reservation a = preview(h1203, SAT_14, 3);
        a.confirm(seat1, NOW);
        persist(a);
        em.flush();

        Reservation b = preview(h1204, SAT_14.plusHours(1), 2);
        b.confirm(seat1, NOW);
        // IDENTITY 키라 persist 시점에 INSERT가 나가므로 persist부터 감싼다.
        assertThatThrownBy(() -> {
            persist(b);
            em.flush();
        })
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("ex_seat_overlap");
    }

    @Test
    void 다른_세대는_다른_좌석이면_같은_시간에_확정할_수_있다() {
        Reservation a = preview(h1203, SAT_14, 3);
        a.confirm(seat1, NOW);
        Reservation b = preview(h1204, SAT_14, 3);
        b.confirm(seat2, NOW);
        persist(a);
        persist(b);
        em.flush();
    }

    @Test
    void 같은_세대가_같은_시간에_좌석_두_개를_확정하면_DB가_거부한다() {
        Reservation a = preview(h1203, SAT_14, 3);
        a.confirm(seat1, NOW);
        persist(a);
        em.flush();

        Reservation b = preview(h1203, SAT_14.plusHours(2), 2);
        b.confirm(seat2, NOW);
        // IDENTITY 키라 persist 시점에 INSERT가 나가므로 persist부터 감싼다.
        assertThatThrownBy(() -> {
            persist(b);
            em.flush();
        })
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("ex_household_overlap");
    }

    @Test
    void 끝과_시작이_맞닿은_예약은_겹침이_아니다() {
        Reservation a = preview(h1203, SAT_14, 3);
        a.confirm(seat1, NOW);
        Reservation b = preview(h1203, SAT_14.plusHours(3), 2);
        b.confirm(seat1, NOW);
        persist(a);
        persist(b);
        em.flush();
    }

    @Test
    void 청크_임베딩을_저장하고_코사인_거리로_조회한다() {
        Doc doc = persist(new Doc(complex.getId(), "06", "승강기 정기 점검 안내", DocType.NOTICE, "본문", "h0",
                "seed/docs/06_공지_승강기점검.md", NOW));
        DocChunk chunk = new DocChunk(doc, 0, null, "102동 승강기 2호기 점검", "c0");
        float[] v = new float[DocChunk.EMBEDDING_DIM];
        v[0] = 1f;
        chunk.attachEmbedding(v);
        persist(chunk);
        em.flush();
        em.clear();

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(
                "SELECT id, embedding <=> CAST(:q AS vector) AS dist FROM doc_chunk ORDER BY dist LIMIT 1")
                .setParameter("q", vectorLiteral(v))
                .getResultList();
        assertThat(rows).hasSize(1);
        assertThat(((Number) rows.get(0)[1]).doubleValue()).isLessThan(1e-6);

        DocChunk loaded = em.find(DocChunk.class, chunk.getId());
        assertThat(loaded.getEmbedding()).hasSize(DocChunk.EMBEDDING_DIM);
        assertThat(loaded.getEmbedding()[0]).isEqualTo(1f);
    }

    @Test
    void 출처_목록을_jsonb로_저장한다() throws Exception {
        ChatSession session = persist(new ChatSession(h1203.getId(), NOW));
        var citations = objectMapper.readTree("""
                [{"doc":"06","section":null,"text":"102동 승강기 2호기","score":0.91}]
                """);
        ChatMessage msg = persist(new ChatMessage(session, MessageRole.ASSISTANT, "답변", "DOCS", false, citations, NOW));
        em.flush();
        em.clear();

        ChatMessage loaded = em.find(ChatMessage.class, msg.getId());
        assertThat(loaded.getCitations().get(0).get("doc").asText()).isEqualTo("06");
    }

    private Reservation preview(Household h, LocalDateTime start, int hours) {
        return Reservation.preview(readingRoom, h, start, start.plusHours(hours), NOW, NOW.plusMinutes(5));
    }

    private <T> T persist(T entity) {
        em.persist(entity);
        return entity;
    }

    private static String vectorLiteral(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
