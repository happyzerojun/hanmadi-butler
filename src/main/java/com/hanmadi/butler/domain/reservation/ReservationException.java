package com.hanmadi.butler.domain.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 예약 규칙 위반·충돌. code는 API 오류 코드, rule은 어떤 규칙에 걸렸는지, alternatives는 바로 누를 수 있는 대안(결정 Q9).
 */
public class ReservationException extends RuntimeException {

    public enum Code {
        RULE_VIOLATION(422), SLOT_CONFLICT(409), HOUSEHOLD_OVERLAP(409), PREVIEW_EXPIRED(410), NOT_FOUND(404),
        INVALID_STATE(409);

        public final int httpStatus;

        Code(int httpStatus) {
            this.httpStatus = httpStatus;
        }
    }

    public enum Rule {
        NOT_RESERVABLE, PAST_TIME, ADVANCE_DAYS, INVALID_HOURS, OPERATING_HOURS, MAX_HOURS_PER_BOOKING,
        MAX_HOURS_PER_DAY, CANCEL_DEADLINE
    }

    public record Alternative(LocalDate date, LocalTime start, LocalTime end, int hours) {
    }

    private final Code code;
    private final Rule rule;
    private final List<Alternative> alternatives;

    public ReservationException(Code code, Rule rule, String message, List<Alternative> alternatives) {
        super(message);
        this.code = code;
        this.rule = rule;
        this.alternatives = alternatives == null ? List.of() : List.copyOf(alternatives);
    }

    public static ReservationException rule(Rule rule, String message, List<Alternative> alternatives) {
        return new ReservationException(Code.RULE_VIOLATION, rule, message, alternatives);
    }

    public static ReservationException of(Code code, String message) {
        return new ReservationException(code, null, message, List.of());
    }

    public Code code() { return code; }
    public Rule rule() { return rule; }
    public List<Alternative> alternatives() { return alternatives; }
}
