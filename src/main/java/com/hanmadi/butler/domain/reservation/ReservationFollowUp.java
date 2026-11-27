package com.hanmadi.butler.domain.reservation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.FollowUp;

/**
 * 예약 이어서 말하기: 거절·미리보기 뒤 "그럼 4시간으로 해줘", "3시로 바꿔줘", "내일로 해줘"를 앞 요청과 합친다.
 * 바뀐 값만 덮어쓰고 나머지(시설·날짜·시각·길이)는 앞 요청에서 가져온다.
 */
@Component
public class ReservationFollowUp implements FollowUp {

    private static final Pattern CUE = Pattern.compile("(그럼|그러면|대신|으로|로\\s*해|로\\s*바꿔|바꿔|변경|해\\s*줘|해줘|해\\s*주세요|할게)");
    private static final Pattern SLOT = Pattern.compile("(\\d+\\s*시간|\\d+\\s*시|오전|오후|저녁|요일|내일|모레|오늘|\\d+\\s*월\\s*\\d+\\s*일)");

    private final ReservationRequestParser parser;
    private final Clock clock;

    public ReservationFollowUp(ReservationRequestParser parser, Clock clock) {
        this.parser = parser;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "reservation";
    }

    @Override
    public Optional<String> rewrite(String question, Map<String, Object> memory) {
        if (memory.isEmpty() || parser.isRequest(question) && hasFacility(question)) {
            return Optional.empty();
        }
        if (!CUE.matcher(question).find() || !SLOT.matcher(question).find() || question.length() > 30) {
            return Optional.empty();
        }
        var now = parser.parse(question, LocalDate.now(clock));
        String facility = (String) memory.get("facility");
        LocalDate date = now.date() != null ? now.date() : (LocalDate) memory.get("date");
        LocalTime start = now.start() != null ? now.start() : (LocalTime) memory.get("start");
        Integer hours = now.hours() != null ? now.hours() : (Integer) memory.get("hours");
        if (facility == null || date == null || start == null || hours == null) {
            return Optional.empty();
        }
        return Optional.of(canonical(facility, date, start, hours));
    }

    @Override
    public void remember(String effectiveQuestion, HandlerResult result, Map<String, Object> memory) {
        if (result.route() != Route.RESERVATION) {
            memory.clear(); // 다른 주제로 넘어가면 잊는다(엉뚱하게 이어받지 않게)
            return;
        }
        var p = parser.parse(effectiveQuestion, LocalDate.now(clock));
        if (p.facility() != null) memory.put("facility", p.facility());
        if (p.date() != null) memory.put("date", p.date());
        if (p.start() != null) memory.put("start", p.start());
        if (p.hours() != null) memory.put("hours", p.hours());
    }

    private boolean hasFacility(String q) {
        return parser.parse(q, LocalDate.now(clock)).facility() != null;
    }

    static String canonical(String facility, LocalDate date, LocalTime start, int hours) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 " + start.getHour() + "시"
                + (start.getMinute() == 30 ? " 반" : "") + "에 " + facility + " " + hours + "시간 잡아줘";
    }
}
