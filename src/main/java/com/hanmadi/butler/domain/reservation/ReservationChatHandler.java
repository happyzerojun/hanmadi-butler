package com.hanmadi.butler.domain.reservation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.AssistantModels.ToolCall;
import com.hanmadi.butler.common.Josa;
import com.hanmadi.butler.core.assistant.DomainHandler;
import com.hanmadi.butler.domain.reservation.ReservationException.Alternative;
import com.hanmadi.butler.domain.reservation.ReservationService.Card;

/**
 * 예약 요청(FR-06, FR-07, 장면 C). reserve_facility 도구를 confirm=false로만 부른다.
 * 확정은 화면의 승인 버튼 → REST에서만 일어난다. 이 처리기에는 확정 경로가 없다(NFR-04).
 */
@Component
public class ReservationChatHandler implements DomainHandler {

    private final ReservationRequestParser parser;
    private final ReservationService reservations;
    private final Clock clock;
    private final ObjectMapper om;

    public ReservationChatHandler(ReservationRequestParser parser, ReservationService reservations, Clock clock,
                                  ObjectMapper om) {
        this.parser = parser;
        this.reservations = reservations;
        this.clock = clock;
        this.om = om;
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public boolean matches(String question) {
        return parser.isRequest(question);
    }

    @Override
    public HandlerResult handle(String question, Long householdId) {
        var p = parser.parse(question, LocalDate.now(clock));
        if (!p.complete()) {
            String need = String.join(", ", p.missing().stream().map(ReservationChatHandler::label).toList());
            String answer = "예약하려면 " + Josa.eulReul(need) + " 알려 주세요. 예: \"토요일 오후 2시에 독서실 3시간 잡아줘\"";
            return new HandlerResult(Route.RESERVATION, answer, List.of(), List.of(), null, null, null, false, null,
                    List.of(Evidence.question(question), Evidence.draft(answer)));
        }
        long t0 = System.nanoTime();
        var args = om.createObjectNode().put("facility", p.facility()).put("date", p.date().toString())
                .put("time", p.start().toString()).put("duration", p.hours()).put("confirm", false);
        try {
            Card card = reservations.preview(householdId, p.facility(), p.date(), p.start(), p.hours());
            var tc = new ToolCall("reserve_facility", args, om.valueToTree(card), ms(t0));
            String answer = card.facility() + " " + dateLabel(card.date()) + " " + card.start() + "~" + card.end()
                    + ", " + card.hours() + "시간으로 예약할까요?\n빈 좌석은 자동으로 배정돼요. 아래 카드에서 승인해 주세요.";
            Map<String, Object> cardView = new LinkedHashMap<>();
            cardView.put("kind", "confirm");
            cardView.put("card", card);
            return new HandlerResult(Route.RESERVATION, answer, List.of(), List.of(tc), cardView, null, null, false,
                    null, List.of(Evidence.question(question), Evidence.tool("reserve_facility · 결과", tc.result().toString()),
                            Evidence.tool("reserve_facility · 날짜", dateLabel(card.date())),
                            Evidence.tool("reserve_facility · 시간", card.start() + "~" + card.end()),
                            Evidence.tool("reserve_facility · 길이", card.hours() + "시간")));
        } catch (ReservationException e) {
            var result = om.createObjectNode().put("error", e.code().name())
                    .put("rule", e.rule() == null ? null : e.rule().name()).put("message", e.getMessage());
            result.set("alternatives", om.valueToTree(e.alternatives()));
            var tc = new ToolCall("reserve_facility", args, result, ms(t0));
            StringBuilder a = new StringBuilder(e.getMessage());
            Map<String, Object> cardView = null;
            if (!e.alternatives().isEmpty()) {
                Alternative alt = e.alternatives().get(0);
                a.append("\n대신 ").append(dateLabel(alt.date())).append(' ').append(alt.start()).append('~')
                        .append(alt.end()).append(", ").append(alt.hours()).append("시간으로 잡을까요?");
                cardView = new LinkedHashMap<>();
                cardView.put("kind", "alternative");
                cardView.put("facility", p.facility());
                cardView.put("alternatives", e.alternatives());
            }
            List<Evidence> evidence = new ArrayList<>(List.of(Evidence.question(question),
                    Evidence.tool("reserve_facility · 결과", result.toString()),
                    Evidence.tool("예약 규칙(코드)", e.getMessage())));
            for (Alternative alt : e.alternatives()) {
                evidence.add(Evidence.tool("reserve_facility · 대안",
                        dateLabel(alt.date()) + " " + alt.start() + "~" + alt.end() + " " + alt.hours() + "시간"));
            }
            return new HandlerResult(Route.RESERVATION, a.toString(), List.of(), List.of(tc), cardView, null, null,
                    false, null, evidence);
        }
    }

    static String dateLabel(LocalDate d) {
        return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일("
                + d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    private static String label(String slot) {
        return switch (slot) {
            case "facility" -> "시설";
            case "date" -> "날짜";
            case "start" -> "시작 시각";
            case "hours" -> "이용 시간";
            default -> slot;
        };
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }
}
