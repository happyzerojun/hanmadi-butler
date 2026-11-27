package com.hanmadi.butler.domain.reservation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.hanmadi.butler.common.Josa;
import com.hanmadi.butler.domain.reservation.ReservationException.Alternative;
import com.hanmadi.butler.domain.reservation.ReservationException.Rule;

/**
 * 시설 규칙 검사(FR-07, 설계 7.1). 미리보기와 확정이 같은 검사기를 쓴다. 숫자 규칙은 모두 시설 데이터(04 문서)에서 온다.
 * 순수 함수라 DB 없이 단위 테스트한다.
 */
public final class ReservationRules {

    private ReservationRules() {
    }

    /**
     * @param confirmedHoursThatDay 그 날 같은 세대가 이 시설에 이미 확정한 시간 합계
     */
    public static void check(Facility f, LocalDateTime now, LocalDate date, LocalTime start, int hours,
                             long confirmedHoursThatDay) {
        String name = f.getName();
        switch (f.getBookingType()) {
            case NONE -> throw ReservationException.rule(Rule.NOT_RESERVABLE,
                    Josa.eunNeun(name) + " 예약 없이 자유롭게 이용할 수 있어요.", List.of());
            case NIGHTLY -> throw ReservationException.rule(Rule.NOT_RESERVABLE,
                    name + " 예약은 이 비서가 처리하지 않아요. 관리사무소에 문의해 주세요.", List.of());
            case HOURLY -> {
            }
        }
        if (hours < 1) {
            throw ReservationException.rule(Rule.INVALID_HOURS, "이용 시간은 1시간 이상이어야 해요.", List.of());
        }
        LocalDateTime startAt = date.atTime(start);
        if (startAt.isBefore(now)) {
            throw ReservationException.rule(Rule.PAST_TIME, "이미 지난 시간은 예약할 수 없어요.", List.of());
        }
        long daysAhead = ChronoUnit.DAYS.between(now.toLocalDate(), date);
        if (daysAhead > f.getAdvanceDays()) {
            throw ReservationException.rule(Rule.ADVANCE_DAYS,
                    "예약은 이용일 기준 " + f.getAdvanceDays() + "일 전부터 할 수 있어요. "
                            + now.toLocalDate().plusDays(f.getAdvanceDays()) + "까지 예약할 수 있어요.", List.of());
        }
        LocalTime open = f.getOpenTime();
        LocalTime close = f.getCloseTime();
        if (start.isBefore(open) || start.plusHours(hours).isAfter(close) || !start.plusHours(hours).isAfter(start)) {
            throw ReservationException.rule(Rule.OPERATING_HOURS,
                    name + " 운영 시간은 " + open + " ~ " + close + "이에요.",
                    alternative(f, date, start, Math.min(hours, f.getMaxHoursPerBooking()), confirmedHoursThatDay));
        }
        if (hours > f.getMaxHoursPerBooking()) {
            throw ReservationException.rule(Rule.MAX_HOURS_PER_BOOKING,
                    Josa.eunNeun(name) + " 1회 최대 " + f.getMaxHoursPerBooking() + "시간까지 예약할 수 있어요.",
                    alternative(f, date, start, f.getMaxHoursPerBooking(), confirmedHoursThatDay));
        }
        if (confirmedHoursThatDay + hours > f.getMaxHoursPerDay()) {
            throw ReservationException.rule(Rule.MAX_HOURS_PER_DAY,
                    Josa.eunNeun(name) + " 하루 최대 " + f.getMaxHoursPerDay() + "시간까지 예약할 수 있어요. 오늘 이미 "
                            + confirmedHoursThatDay + "시간을 예약했어요.",
                    alternative(f, date, start, hours, confirmedHoursThatDay));
        }
    }

    /** 같은 시작 시각에서 규칙을 모두 지키는 가장 긴 길이(최대 desiredHours). 없으면 빈 목록. */
    static List<Alternative> alternative(Facility f, LocalDate date, LocalTime start, int desiredHours,
                                         long confirmedHoursThatDay) {
        if (start.isBefore(f.getOpenTime()) || !start.isBefore(f.getCloseTime())) {
            return List.of();
        }
        long untilClose = ChronoUnit.HOURS.between(start, f.getCloseTime());
        long dayLeft = f.getMaxHoursPerDay() - confirmedHoursThatDay;
        int h = (int) Math.min(Math.min(desiredHours, f.getMaxHoursPerBooking()), Math.min(untilClose, dayLeft));
        if (h < 1) {
            return List.of();
        }
        return List.of(new Alternative(date, start, start.plusHours(h), h));
    }
}
