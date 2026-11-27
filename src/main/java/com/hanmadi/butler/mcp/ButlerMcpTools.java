package com.hanmadi.butler.mcp;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.DocsAnswerer;
import com.hanmadi.butler.domain.energy.EnergyQueryService;
import com.hanmadi.butler.domain.energy.EnergyQueryService.NoDataException;
import com.hanmadi.butler.domain.energy.EnergyType;
import com.hanmadi.butler.domain.reservation.ReservationException;
import com.hanmadi.butler.domain.reservation.ReservationService;

/**
 * MCP 도구 3개(설계 4.2, SVC_01 4.2). REST·채팅과 같은 서비스를 그대로 부르므로 결과가 다를 수 없다.
 * reserve_facility는 confirm=true를 거부한다. 확정은 사람이 앱 화면의 확인 카드에서만 한다(설계 D4, NFR-04).
 * 데모 세대(101동 1203호, id=1)로 고정한다. 실제 연동 시 기존 앱 인증의 세대 정보로 바꾼다.
 */
@Component
public class ButlerMcpTools {

    static final long HOUSEHOLD_ID = 1L;
    static final long COMPLEX_ID = 1L;

    private final DocsAnswerer docs;
    private final EnergyQueryService energy;
    private final ReservationService reservations;

    public ButlerMcpTools(DocsAnswerer docs, EnergyQueryService energy, ReservationService reservations) {
        this.docs = docs;
        this.energy = energy;
        this.reservations = reservations;
    }

    @Tool(name = "search_docs", description = "가상 단지 한울마을의 관리규약·공지·안내 문서에서 질문의 근거 문단을 찾는다. "
            + "근거가 부족하면 answerable=false와 빈 목록을 돌려준다. 이때는 추측하지 말고 관리사무소 문의를 안내한다.")
    public Map<String, Object> searchDocs(@ToolParam(description = "입주민 질문(한국어)") String question) {
        var r = docs.searchDocs(COMPLEX_ID, question);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("answerable", r.answerable());
        out.put("results", r.citations().stream().map(c -> Map.of(
                "doc", c.docTitle(), "section", c.section() == null ? "" : c.section(),
                "text", c.text(), "score", c.score())).toList());
        out.put("reason", r.verdict().reason());
        out.put("virtualData", true);
        return out;
    }

    @Tool(name = "get_energy_usage", description = "데모 세대의 월별 전기·가스·수도 사용량과 전월 대비, 같은 평형대 평균 대비 증감(%)을 "
            + "계산해 돌려준다. 숫자는 이 결과만 사용하고 직접 계산하지 않는다.")
    public Object getEnergyUsage(
            @ToolParam(description = "조회할 달, YYYY-MM 형식(예: 2026-11)") String month,
            @ToolParam(description = "ELECTRICITY(전기), GAS(가스), WATER(수도) 중 하나") String type) {
        try {
            return energy.usage(HOUSEHOLD_ID, YearMonth.parse(month), EnergyType.valueOf(type.toUpperCase()));
        } catch (NoDataException e) {
            return Map.of("error", "NO_DATA", "message", e.getMessage());
        }
    }

    @Tool(name = "reserve_facility", description = "독서실 예약 미리보기(확인 카드)를 만든다. 확정하지 않는다. "
            + "규칙(1회 최대 4시간, 하루 8시간, 14일 전부터, 운영 시간)에 어긋나면 사유와 대안을 돌려준다. "
            + "confirm=true는 지원하지 않으며, 확정은 입주민이 앱 화면의 확인 카드에서 승인해야 한다.")
    public Object reserveFacility(
            @ToolParam(description = "시설 이름(독서실)") String facility,
            @ToolParam(description = "이용 날짜, YYYY-MM-DD") String date,
            @ToolParam(description = "시작 시각, HH:mm(24시간)") String time,
            @ToolParam(description = "이용 시간(시간 단위 정수)") int duration,
            @ToolParam(description = "항상 false. true는 거부된다", required = false) Boolean confirm) {
        if (Boolean.TRUE.equals(confirm)) {
            return Map.of("error", "CONFIRM_NOT_ALLOWED",
                    "message", "예약 확정은 입주민이 앱 화면의 확인 카드에서 승인해야 합니다. 미리보기만 만들 수 있습니다.");
        }
        try {
            return reservations.preview(HOUSEHOLD_ID, facility, LocalDate.parse(date), LocalTime.parse(time),
                    duration);
        } catch (ReservationException e) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("error", e.code().name());
            out.put("rule", e.rule() == null ? "" : e.rule().name());
            out.put("message", e.getMessage());
            out.put("alternatives", e.alternatives());
            return out;
        }
    }

    List<String> toolNames() {
        return List.of("search_docs", "get_energy_usage", "reserve_facility");
    }
}
