package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.core.assistant.AssistantModels.ChatReply;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.domain.defect.DefectReport;
import com.hanmadi.butler.domain.defect.DefectReportRepository;
import com.hanmadi.butler.domain.defect.DefectService;
import com.hanmadi.butler.domain.defect.DefectService.Card;
import com.hanmadi.butler.mcp.ButlerMcpTools;

/** 하자보수 AS 접수(선택 기능 5). 데모 기준일 2026-11-30(월) → 영업일 2일 뒤 12/2(수). */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class DefectIntegrationTest {

    @Autowired DemoResetService reset;
    @Autowired ChatService chat;
    @Autowired DefectService defects;
    @Autowired DefectReportRepository reports;
    @Autowired ButlerMcpTools mcp;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @SuppressWarnings("unchecked")
    private Card card(ChatReply r) {
        Map<String, Object> view = (Map<String, Object>) r.card();
        assertThat(view.get("kind")).isEqualTo("defect");
        return (Card) view.get("card");
    }

    @Test
    void 접수_요청은_확인_카드만_만들고_근거를_보여_준다() {
        ChatReply r = chat.chat(null, 1L, "욕실 타일이 깨졌어, AS 접수해 줘");
        assertThat(r.route()).isEqualTo(Route.DEFECT);
        assertThat(r.answer()).contains("욕실 타일 하자로 AS를 접수할까요?")
                .contains("영업일 기준 2일 이내(12월 2일(수)까지)");
        assertThat(r.citations()).singleElement().satisfies(c -> assertThat(c.docNo()).isEqualTo("10"));
        assertThat(r.numberCheck().passed()).as(r.numberCheck().toString()).isTrue();
        Card c = card(r);
        assertThat(c.contactBy()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(c.warranty()).isNull(); // 문서에 타일 기간은 없다(지어내지 않음)
        assertThat(reports.countByStatus(DefectReport.Status.RECEIVED)).isZero();
    }

    @Test
    void 승인하면_접수번호가_나오고_다시_눌러도_같다() {
        Card c = card(chat.chat(null, 1L, "욕실 타일이 깨졌어, AS 접수해 줘"));
        Card ok = defects.confirm(c.reportId(), 1L);
        assertThat(ok.status()).isEqualTo(DefectReport.Status.RECEIVED);
        assertThat(ok.receiptNo()).isEqualTo("AS-20261130-0001");
        assertThat(defects.confirm(c.reportId(), 1L).receiptNo()).isEqualTo("AS-20261130-0001");
    }

    @Test
    void 문서에_있는_하자담보_기간을_알려_준다() {
        Card dobae = card(chat.chat(null, 1L, "안방 도배가 들떴어요 수리해 줘"));
        assertThat(dobae.warranty()).isEqualTo("도배 2년");
        ChatReply leak = chat.chat(null, 1L, "천장에서 물이 새요 AS 접수해 줘");
        Card c = card(leak);
        assertThat(c.urgent()).isTrue();
        assertThat(c.category()).isEqualTo("누수·방수");
        assertThat(c.warranty()).isEqualTo("방수 5년");
        assertThat(leak.answer()).contains("당직실(내선 100)");
        assertThat(leak.numberCheck().passed()).isTrue();
    }

    @Test
    void 규정_질문은_접수가_아니라_문서로_답한다() {
        assertThat(chat.chat(null, 1L, "도배 하자는 몇 년까지 보수받아?").route()).isEqualTo(Route.DOCS);
        assertThat(chat.chat(null, 1L, "AS 접수는 어떻게 해?").route()).isEqualTo(Route.DOCS);
    }

    @Test
    void 다른_세대는_승인할_수_없고_MCP는_접수를_확정하지_않는다() {
        Card c = card(chat.chat(null, 1L, "욕실 타일이 깨졌어, AS 접수해 줘"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> defects.confirm(c.reportId(), 999L))
                .hasMessageContaining("찾지 못했어요");
        // MCP 확정 요청은 도구 오류(isError=true)로 거부된다
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> mcp.requestDefectRepair("현관문 손잡이가 고장났어", true))
                .hasMessageStartingWith("CONFIRM_NOT_ALLOWED");
        assertThat(reports.countByStatus(DefectReport.Status.RECEIVED)).isZero();
    }
}
