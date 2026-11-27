package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.domain.reservation.ReservationRepository;
import com.hanmadi.butler.domain.reservation.ReservationService.Card;
import com.hanmadi.butler.domain.reservation.ReservationStatus;
import com.hanmadi.butler.mcp.ButlerMcpTools;

@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class McpToolsTest {

    @Autowired DemoResetService reset;
    @Autowired ButlerMcpTools tools;
    @Autowired ToolCallbackProvider provider;
    @Autowired ReservationRepository reservations;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void MCP_도구_4개가_등록된다() {
        assertThat(Arrays.stream(provider.getToolCallbacks()).map(t -> t.getToolDefinition().name()))
                .containsExactlyInAnyOrder("search_docs", "get_energy_usage", "reserve_facility",
                        "request_defect_repair");
    }

    @Test
    void 예약_확정은_MCP에서_거부된다() {
        // 도구 오류로 던진다 → MCP 응답 isError=true
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> tools.reserveFacility("독서실", "2026-12-05", "14:00", 3, true))
                .isInstanceOf(ButlerMcpTools.ConfirmNotAllowedException.class)
                .hasMessageStartingWith("CONFIRM_NOT_ALLOWED");
        assertThat(reservations.count()).isZero();
    }

    @Test
    void AS_접수_확정도_MCP에서_거부되고_도구_호출_경로에서도_오류로_나간다() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tools.requestDefectRepair("욕실 타일이 깨졌어요", true))
                .hasMessageStartingWith("CONFIRM_NOT_ALLOWED");
        var cb = Arrays.stream(provider.getToolCallbacks())
                .filter(t -> t.getToolDefinition().name().equals("reserve_facility")).findFirst().orElseThrow();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cb.call(
                        "{\"facility\":\"독서실\",\"date\":\"2026-12-05\",\"time\":\"14:00\",\"duration\":3,\"confirm\":true}"))
                .hasMessageContaining("CONFIRM_NOT_ALLOWED");
        assertThat(reservations.count()).isZero();
    }

    @Test
    void 미리보기는_만들지만_확정하지_않는다() {
        Card card = (Card) tools.reserveFacility("독서실", "2026-12-05", "14:00", 3, false);
        assertThat(card.status()).isEqualTo(ReservationStatus.PREVIEW);
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isZero();
    }

    @Test
    void 문서_검색과_찾지_못함() {
        assertThat(tools.searchDocs("비닐은 무슨 요일에 버려?").get("answerable")).isEqualTo(true);
        assertThat(tools.searchDocs("수영장 운영 시간 알려줘").get("answerable")).isEqualTo(false);
    }
}
