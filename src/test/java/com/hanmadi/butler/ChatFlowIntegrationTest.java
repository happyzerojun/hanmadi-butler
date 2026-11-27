package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.core.assistant.AssistantModels.ChatReply;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.core.assistant.DocsAnswerer;
import com.hanmadi.butler.core.ingest.DocumentService;
import com.hanmadi.butler.core.ingest.SeedDocumentReader;
import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.domain.energy.EnergyChatHandler;
import com.hanmadi.butler.domain.reservation.ReservationRepository;
import com.hanmadi.butler.domain.reservation.ReservationStatus;

/** 영상 장면 A·B·C를 대화 API 수준에서 끝까지 돌린다(템플릿 답변, 키 없음). */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class ChatFlowIntegrationTest {

    @Autowired DemoResetService reset;
    @Autowired ChatService chat;
    @Autowired ReservationRepository reservations;
    @Autowired DocumentService documents;
    @Autowired SeedDocumentReader reader;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    ChatReply ask(String q) {
        ChatReply r = chat.chat(null, 1L, q);
        System.out.printf("Q: %s%n[%s] %s%n  숫자검사=%s 도구=%s%n", q, r.route(), r.answer(), r.numberCheck(),
                r.toolCalls().stream().map(t -> t.name() + t.result()).toList());
        return r;
    }

    @Test
    void 장면A_승강기_점검_공지를_출처와_함께_답한다() {
        ChatReply r = ask("다음 주에 엘리베이터 점검 있어?");
        assertThat(r.route()).isEqualTo(Route.DOCS);
        assertThat(r.notFound()).isFalse();
        assertThat(r.citations().get(0).docNo()).isEqualTo("06");
        assertThat(r.answer()).contains("2026년 12월 8일(화) 오전 10시 ~ 오후 3시");
        assertThat(r.citations().get(0).highlightLine()).isGreaterThanOrEqualTo(0);
        assertThat(r.toolCalls()).extracting(t -> t.name()).containsExactly("search_docs");
        assertThat(r.numberCheck().passed()).isTrue();
        assertThat(r.virtualData()).isTrue();
    }

    @Test
    void 단수_일정은_일시_줄을_인용한다() {
        assertThat(ask("단수는 언제 해?").answer()).contains("2026년 12월 12일(토)");
    }

    @Test
    void 장면A_비닐은_수요일() {
        ChatReply r = ask("비닐은 무슨 요일에 버려?");
        assertThat(r.citations().get(0).docNo()).isEqualTo("07");
        assertThat(r.answer()).contains("수요일");
    }

    @Test
    void 장면A_수영장은_찾지_못했다고_답한다() {
        ChatReply r = ask("수영장 운영 시간 알려줘");
        assertThat(r.notFound()).isTrue();
        assertThat(r.answer()).isEqualTo(DocsAnswerer.NOT_FOUND_TEXT);
        assertThat(r.citations()).isEmpty();
        // 관련 문서 링크 거름: 핵심어 '수영장'이 있는 문단이 없으므로 링크 없음
        assertThat(r.card()).isNull();
    }

    @Test
    void 장면A_새_공지를_올리면_같은_질문에_바로_답한다() {
        String q = "주차장 도장 공사 언제야?";
        ChatReply before = ask(q);
        assertThat(before.notFound()).isTrue();
        // 결정 1: 찾지 못함은 그대로, 관련 문서는 링크로만(답 문장·인용·형광펜·숫자 없음)
        assertThat(before.answer()).isEqualTo(DocsAnswerer.NOT_FOUND_TEXT).doesNotContainPattern("\\d");
        assertThat(before.citations()).isEmpty();
        assertThat(before.numberCheck().passed()).isTrue();
        var related = (DocsAnswerer.RelatedDocs) before.card();
        assertThat(related.kind()).isEqualTo("related");
        assertThat(related.docs()).hasSizeBetween(1, 2)
                .allSatisfy(c -> assertThat(c.docTitle() + c.section() + c.text()).containsAnyOf("주차장", "공사"))
                .allSatisfy(c -> assertThat(c.highlightLine()).isEqualTo(-1));

        var notice = reader.read(Path.of("seed/demo/11_공지_주차장도장공사.md"));
        var up = documents.upsert(1L, null, notice.title(), notice.docType(), notice.body());
        assertThat(up.docNo()).isEqualTo("11");
        assertThat(up.chunksAdded()).isEqualTo(1);

        ChatReply after = ask(q);
        assertThat(after.notFound()).isFalse();
        assertThat(after.citations().get(0).docNo()).isEqualTo("11");
        assertThat(after.answer()).contains("12월 14일");
    }

    @Test
    void 장면B_이번_달_전기는_도구_숫자로_답한다() {
        ChatReply r = ask("이번 달 전기 왜 많이 나왔어?");
        assertThat(r.route()).isEqualTo(Route.ENERGY);
        assertThat(r.answer()).contains("340kWh").contains("42% 많아요").contains("전열 기구");
        assertThat(r.footer()).isEqualTo(EnergyChatHandler.FOOTER);
        assertThat(r.toolCalls()).extracting(t -> t.name()).containsExactly("get_energy_usage");
        assertThat(r.citations()).singleElement().satisfies(c -> assertThat(c.docNo()).isEqualTo("09"));
        @SuppressWarnings("unchecked")
        List<Object> series = (List<Object>) ((Map<String, Object>) r.chart()).get("series");
        assertThat(series).hasSize(12);
        assertThat(r.numberCheck().passed()).as(r.numberCheck().toString()).isTrue();
    }

    @Test
    void 지난_7월_전기() {
        ChatReply r = ask("지난 7월 전기 사용량은 얼마였어?");
        assertThat(r.answer()).contains("2026년 7월").contains("330kWh");
        assertThat(r.numberCheck().passed()).isTrue();
    }

    @Test
    void 장면C_독서실_예약은_확인_카드만_만든다() {
        ChatReply r = ask("토요일 오후 2시에 독서실 3시간 잡아줘");
        assertThat(r.route()).isEqualTo(Route.RESERVATION);
        assertThat(r.answer()).contains("12월 5일(토) 14:00~17:00, 3시간");
        @SuppressWarnings("unchecked")
        Map<String, Object> card = (Map<String, Object>) r.card();
        assertThat(card.get("kind")).isEqualTo("confirm");
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isZero();
        assertThat(r.toolCalls().get(0).args().get("confirm").asBoolean()).isFalse();
        assertThat(r.numberCheck().passed()).isTrue();
    }

    @Test
    void 장면C_6시간은_거절과_4시간_대안() {
        ChatReply r = ask("토요일 오후 2시에 독서실 6시간 잡아줘");
        assertThat(r.answer()).contains("1회 최대 4시간").contains("14:00~18:00, 4시간");
        @SuppressWarnings("unchecked")
        Map<String, Object> card = (Map<String, Object>) r.card();
        assertThat(card.get("kind")).isEqualTo("alternative");
        assertThat(r.numberCheck().passed()).isTrue();
    }

    @Test
    void 예약_규칙_질문은_문서로_답한다() {
        ChatReply r = ask("독서실 하루에 몇 시간까지 예약할 수 있어?");
        assertThat(r.route()).isEqualTo(Route.DOCS);
        assertThat(r.citations().get(0).docNo()).isEqualTo("04");
    }

    @Test
    void 빠진_정보는_되묻는다() {
        ChatReply r = ask("독서실 잡아줘");
        assertThat(r.route()).isEqualTo(Route.RESERVATION);
        assertThat(r.answer()).contains("날짜").contains("시작 시각").contains("이용 시간");
    }

    @Test
    void 범위_밖_질문() {
        ChatReply r = ask("오늘 날씨 어때?");
        assertThat(r.route()).isEqualTo(Route.OUT_OF_SCOPE);
        assertThat(r.answer()).isEqualTo(ChatService.OUT_OF_SCOPE_TEXT);
    }

    @Test
    void 이어서_말하기_거절_뒤_그럼_4시간으로() {
        ChatReply first = chat.chat(null, 1L, "토요일 오후 2시에 독서실 6시간 잡아줘");
        ChatReply next = chat.chat(first.sessionId(), 1L, "그럼 4시간으로 해줘");
        assertThat(next.followUp()).contains("12월 5일 14시에 독서실 4시간 잡아줘");
        assertThat(next.route()).isEqualTo(Route.RESERVATION);
        assertThat(next.answer()).contains("14:00~18:00, 4시간");
        ChatReply moved = chat.chat(first.sessionId(), 1L, "3시로 바꿔줘");
        assertThat(moved.answer()).contains("15:00~19:00, 4시간");
    }

    @Test
    void 이어서_말하기_가스는() {
        ChatReply first = chat.chat(null, 1L, "이번 달 전기 왜 많이 나왔어?");
        ChatReply gas = chat.chat(first.sessionId(), 1L, "가스는?");
        assertThat(gas.route()).isEqualTo(Route.ENERGY);
        assertThat(gas.answer()).contains("2026년 11월 가스 사용량은 42m3");
        ChatReply prev = chat.chat(first.sessionId(), 1L, "지난달은?");
        assertThat(prev.answer()).contains("2026년 10월 가스 사용량은 28m3");
        assertThat(prev.numberCheck().passed()).isTrue();
    }

    @Test
    void 주제가_바뀌면_이어받지_않는다() {
        ChatReply first = chat.chat(null, 1L, "이번 달 전기 왜 많이 나왔어?");
        chat.chat(first.sessionId(), 1L, "비닐은 무슨 요일에 버려?");
        ChatReply r = chat.chat(first.sessionId(), 1L, "가스는?");
        assertThat(r.followUp()).isNull();
        assertThat(r.route()).isNotEqualTo(Route.ENERGY);
    }

    @Test
    void 새_대화에서는_이어받을_것이_없다() {
        ChatReply r = chat.chat(null, 1L, "그럼 4시간으로 해줘");
        assertThat(r.followUp()).isNull();
    }
}
