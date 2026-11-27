package com.hanmadi.butler.domain.reservation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import com.hanmadi.butler.domain.complex.Household;
import com.hanmadi.butler.domain.complex.HouseholdRepository;
import com.hanmadi.butler.domain.reservation.ReservationException.Code;
import com.hanmadi.butler.domain.reservation.ReservationException.Rule;

import jakarta.persistence.EntityManager;

/**
 * reserve_facility 도구의 본체(FR-06, FR-07). 미리보기(확인 카드)와 확정을 나눈다.
 * 확정은 사용자가 카드에서 승인했을 때 REST로만 호출된다(LLM·MCP 경로 없음, 설계 D4).
 *
 * 동시성(설계 7.2): 확정 트랜잭션은 시설 행을 잠가 줄을 세운다. 그래서 좌석 배정과 하루 8시간 합계가 경쟁하지 않는다.
 * 그래도 서비스에 버그가 있으면 DB의 EXCLUDE 제약이 겹친 확정을 막는다(최종 방어선).
 */
@Service
public class ReservationService {

    private final Clock clock;
    private final FacilityRepository facilities;
    private final HouseholdRepository households;
    private final ReservationRepository reservations;
    private final EntityManager em;
    private final int previewTtlMinutes;

    public ReservationService(Clock clock, FacilityRepository facilities, HouseholdRepository households,
                              ReservationRepository reservations, EntityManager em,
                              @Value("${app.reservation.preview-ttl-minutes:5}") int previewTtlMinutes) {
        this.clock = clock;
        this.facilities = facilities;
        this.households = households;
        this.reservations = reservations;
        this.em = em;
        this.previewTtlMinutes = previewTtlMinutes;
    }

    /** 확인 카드 데이터(결정 Q8: 좌석은 확정 때 자동 배정). */
    public record Card(Long reservationId, String facility, LocalDate date, LocalTime start, LocalTime end, int hours,
                       ReservationStatus status, Integer seatNo, LocalDateTime expiresAt, String seatNote) {

        static Card of(Reservation r) {
            return new Card(r.getId(), r.getFacility().getName(), r.getStartAt().toLocalDate(),
                    r.getStartAt().toLocalTime(), r.getEndAt().toLocalTime(), (int) r.hours(), r.getStatus(),
                    r.getSeat() == null ? null : r.getSeat().getSeatNo(), r.getExpiresAt(),
                    r.getSeat() == null ? "빈 좌석 자동 배정" : "좌석 " + r.getSeat().getSeatNo() + "번");
        }
    }

    /** 규칙 위반은 쓰기 전에 던지므로, 바깥 대화 트랜잭션을 되돌리지 않는다. */
    @Transactional(noRollbackFor = ReservationException.class)
    public Card preview(Long householdId, String facilityName, LocalDate date, LocalTime start, int hours) {
        LocalDateTime now = LocalDateTime.now(clock);
        Household h = household(householdId);
        Facility f = facilities.findByName(facilityName)
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "'" + facilityName + "' 시설이 없어요."));
        ReservationRules.check(f, now, date, start, hours, confirmedHours(h, f, date));
        LocalDateTime startAt = date.atTime(start);
        LocalDateTime endAt = startAt.plusHours(hours);
        checkHouseholdOverlap(h, f, startAt, endAt);
        if (findFreeSeat(f, startAt, endAt) == null) {
            throw ReservationException.of(Code.SLOT_CONFLICT, "그 시간에는 빈 좌석이 없어요.");
        }
        Reservation r = reservations.save(
                Reservation.preview(f, h, startAt, endAt, now, now.plusMinutes(previewTtlMinutes)));
        return Card.of(r);
    }

    @Transactional(noRollbackFor = ReservationException.class)
    public Card confirm(Long reservationId, Long householdId) {
        LocalDateTime now = LocalDateTime.now(clock);
        Reservation peek = owned(reservationId, householdId, false);
        Facility f = facilities.findByIdForUpdate(peek.getFacility().getId()).orElseThrow();
        Reservation r = owned(reservationId, householdId, true);
        em.refresh(r);

        if (r.getStatus() == ReservationStatus.CONFIRMED) {
            return Card.of(r); // 같은 승인을 두 번 눌러도 결과가 같다(멱등)
        }
        if (r.getStatus() == ReservationStatus.CANCELED) {
            throw ReservationException.of(Code.INVALID_STATE, "취소된 예약은 확정할 수 없어요.");
        }
        if (r.isExpired(now)) {
            r.cancel("PREVIEW_EXPIRED");
            throw ReservationException.of(Code.PREVIEW_EXPIRED, "확인 카드 유효 시간이 지났어요. 다시 요청해 주세요.");
        }
        // 미리보기 이후 상황이 바뀌었을 수 있으므로 규칙을 다시 검사한다.
        LocalDate date = r.getStartAt().toLocalDate();
        ReservationRules.check(f, now, date, r.getStartAt().toLocalTime(), (int) r.hours(),
                confirmedHours(r.getHousehold(), f, date));
        checkHouseholdOverlap(r.getHousehold(), f, r.getStartAt(), r.getEndAt());
        FacilitySeat seat = findFreeSeat(f, r.getStartAt(), r.getEndAt());
        if (seat == null) {
            throw ReservationException.of(Code.SLOT_CONFLICT, "그 사이 좌석이 모두 찼어요.");
        }
        r.confirm(seat, now);
        try {
            reservations.flush();
        } catch (DataIntegrityViolationException e) {
            // EXCLUDE 제약(최종 방어선)에 걸렸다. DB 트랜잭션은 이미 실패 상태라 반드시 되돌린다.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            throw ReservationException.of(Code.SLOT_CONFLICT, "다른 예약과 시간이 겹쳐요.");
        }
        return Card.of(r);
    }

    @Transactional
    public Card cancel(Long reservationId, Long householdId) {
        LocalDateTime now = LocalDateTime.now(clock);
        Reservation r = owned(reservationId, householdId, true);
        switch (r.getStatus()) {
            case PREVIEW -> r.cancel("CARD_CANCELED");
            case CONFIRMED -> {
                if (!now.isBefore(r.getStartAt().minusHours(1))) {
                    throw ReservationException.rule(Rule.CANCEL_DEADLINE,
                            "이용 시작 1시간 전까지만 취소할 수 있어요.", List.of());
                }
                r.cancel("USER_CANCELED");
            }
            case CANCELED -> {
            }
        }
        return Card.of(r);
    }

    private Household household(Long householdId) {
        return households.findById(householdId)
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "세대를 찾지 못했어요."));
    }

    private Reservation owned(Long reservationId, Long householdId, boolean lock) {
        Reservation r = (lock ? reservations.findByIdForUpdate(reservationId) : reservations.findById(reservationId))
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "예약을 찾지 못했어요."));
        if (!r.getHousehold().getId().equals(householdId)) {
            // 다른 세대의 예약은 없는 것처럼 다룬다(세대 단위 접근 제한, NFR-05)
            throw ReservationException.of(Code.NOT_FOUND, "예약을 찾지 못했어요.");
        }
        return r;
    }

    private long confirmedHours(Household h, Facility f, LocalDate date) {
        return reservations.findConfirmedOnDay(h, f, date.atStartOfDay(), date.plusDays(1).atStartOfDay())
                .stream().mapToLong(Reservation::hours).sum();
    }

    private void checkHouseholdOverlap(Household h, Facility f, LocalDateTime from, LocalDateTime to) {
        if (!reservations.findConfirmedOverlapping(h, f, from, to).isEmpty()) {
            throw ReservationException.of(Code.HOUSEHOLD_OVERLAP, "그 시간에 이미 " + f.getName() + " 예약이 있어요.");
        }
    }

    private FacilitySeat findFreeSeat(Facility f, LocalDateTime from, LocalDateTime to) {
        @SuppressWarnings("unchecked")
        List<FacilitySeat> seats = em.createNativeQuery("""
                SELECT s.* FROM facility_seat s
                WHERE s.facility_id = :f
                  AND NOT EXISTS (SELECT 1 FROM reservation r
                                  WHERE r.seat_id = s.id AND r.status = 'CONFIRMED'
                                    AND r.period && tsrange(CAST(:from AS timestamp), CAST(:to AS timestamp), '[)'))
                ORDER BY s.seat_no
                LIMIT 1
                """, FacilitySeat.class)
                .setParameter("f", f.getId())
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        return seats.isEmpty() ? null : seats.get(0);
    }
}
