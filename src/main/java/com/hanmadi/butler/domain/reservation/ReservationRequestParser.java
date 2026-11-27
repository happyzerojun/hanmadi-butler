package com.hanmadi.butler.domain.reservation;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * "토요일 오후 2시에 독서실 3시간 잡아줘" 같은 예약 요청에서 시설·날짜·시작 시각·길이를 뽑는다(규칙 기반, LLM 없음).
 * 날짜는 데모 기준일(today)로 해석한다. 빠진 값은 missing에 담아 되묻는다.
 */
@Component
public class ReservationRequestParser {

    private static final Pattern REQUEST = Pattern.compile(
            "(잡아\\s*줘|잡아\\s*줄래|잡아\\s*주세요|예약\\s*해\\s*줘|예약\\s*해\\s*주세요|예약\\s*할게|예약하고\\s*싶|잡고\\s*싶|예약\\s*부탁)");
    private static final Map<String, String> FACILITY_ALIASES = Map.of(
            "독서실", "독서실", "열람실", "독서실", "스터디룸", "독서실",
            "피트니스", "피트니스", "헬스장", "피트니스", "헬스", "피트니스",
            "게스트룸", "게스트룸", "게스트하우스", "게스트룸");
    private static final Map<String, DayOfWeek> DAYS = Map.of(
            "월요일", DayOfWeek.MONDAY, "화요일", DayOfWeek.TUESDAY, "수요일", DayOfWeek.WEDNESDAY,
            "목요일", DayOfWeek.THURSDAY, "금요일", DayOfWeek.FRIDAY, "토요일", DayOfWeek.SATURDAY,
            "일요일", DayOfWeek.SUNDAY);
    private static final Pattern WEEKDAY = Pattern.compile("(다음\\s*주|이번\\s*주)?\\s*([월화수목금토일]요일)");
    private static final Pattern MONTH_DAY = Pattern.compile("(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일");
    private static final Pattern TIME = Pattern.compile("(오전|오후|아침|저녁|밤)?\\s*(\\d{1,2})\\s*시(\\s*반)?(?!\\s*간)");
    private static final Pattern HOURS = Pattern.compile("(\\d{1,2})\\s*시간");

    public record Parsed(String facility, LocalDate date, LocalTime start, Integer hours, List<String> missing) {
        public boolean complete() {
            return missing.isEmpty();
        }
    }

    /** 예약을 "해 달라는" 요청인가. "예약할 수 있어?" 같은 규칙 질문은 아니다. */
    public boolean isRequest(String text) {
        return REQUEST.matcher(text).find();
    }

    public Parsed parse(String text, LocalDate today) {
        String facility = null;
        int bestPos = Integer.MAX_VALUE;
        for (var e : FACILITY_ALIASES.entrySet()) {
            int pos = text.indexOf(e.getKey());
            if (pos >= 0 && pos < bestPos) {
                bestPos = pos;
                facility = e.getValue();
            }
        }
        LocalDate date = parseDate(text, today);
        Integer hours = null;
        Matcher h = HOURS.matcher(text);
        if (h.find()) {
            hours = Integer.parseInt(h.group(1));
        }
        LocalTime start = parseTime(text);

        List<String> missing = new ArrayList<>();
        if (facility == null) missing.add("facility");
        if (date == null) missing.add("date");
        if (start == null) missing.add("start");
        if (hours == null) missing.add("hours");
        return new Parsed(facility, date, start, hours, List.copyOf(missing));
    }

    static LocalDate parseDate(String text, LocalDate today) {
        if (text.contains("모레")) return today.plusDays(2);
        if (text.contains("내일")) return today.plusDays(1);
        if (text.contains("오늘")) return today;
        Matcher md = MONTH_DAY.matcher(text);
        if (md.find()) {
            LocalDate d = LocalDate.of(today.getYear(), Integer.parseInt(md.group(1)), Integer.parseInt(md.group(2)));
            return d.isBefore(today) ? d.plusYears(1) : d;
        }
        Matcher w = WEEKDAY.matcher(text);
        if (w.find()) {
            DayOfWeek dow = DAYS.get(w.group(2));
            String which = w.group(1) == null ? "" : w.group(1).replace(" ", "");
            LocalDate thisWeekMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if (which.equals("다음주")) {
                return thisWeekMonday.plusWeeks(1).with(TemporalAdjusters.nextOrSame(dow));
            }
            if (which.equals("이번주")) {
                return thisWeekMonday.with(TemporalAdjusters.nextOrSame(dow));
            }
            return today.with(TemporalAdjusters.nextOrSame(dow));
        }
        return null;
    }

    static LocalTime parseTime(String text) {
        Matcher t = TIME.matcher(text);
        while (t.find()) {
            int hour = Integer.parseInt(t.group(2));
            String ampm = t.group(1);
            boolean pm = "오후".equals(ampm) || "저녁".equals(ampm) || "밤".equals(ampm);
            if (pm && hour < 12) {
                hour += 12;
            } else if (ampm == null && hour >= 1 && hour <= 6) {
                hour += 12; // "2시"는 보통 오후 2시
            }
            if (hour > 23) {
                continue;
            }
            return LocalTime.of(hour, t.group(3) != null ? 30 : 0);
        }
        return null;
    }
}
