package com.hanmadi.butler.domain.reservation;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

import com.hanmadi.butler.domain.complex.Household;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 예약. PREVIEW는 확인 카드일 뿐 좌석을 잡지 않고, 확정할 때 좌석을 배정한다.
 * period(tsrange)는 DB 생성 컬럼이라 매핑하지 않는다. 겹침 금지는 EXCLUDE 제약이 최종 방어선이다.
 * 규칙(4시간, 하루 8시간, 14일, 운영 시간) 검사는 서비스 코드가 한다.
 */
@Entity
@Table(name = "reservation")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "facility_id", nullable = false)
    private Facility facility;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "seat_id")
    private FacilitySeat seat;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ReservationStatus status;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "canceled_reason", length = 40)
    private String canceledReason;

    protected Reservation() {
    }

    public static Reservation preview(Facility facility, Household household, LocalDateTime startAt,
                                      LocalDateTime endAt, LocalDateTime now, LocalDateTime expiresAt) {
        if (!endAt.isAfter(startAt)) {
            throw new IllegalArgumentException("종료 시각은 시작 시각보다 뒤여야 한다");
        }
        Reservation r = new Reservation();
        r.facility = Objects.requireNonNull(facility);
        r.household = Objects.requireNonNull(household);
        r.startAt = startAt;
        r.endAt = endAt;
        r.status = ReservationStatus.PREVIEW;
        r.createdAt = now;
        r.expiresAt = expiresAt;
        return r;
    }

    public boolean isExpired(LocalDateTime now) {
        return status == ReservationStatus.PREVIEW && expiresAt != null && !now.isBefore(expiresAt);
    }

    /** 사용자가 확인 카드에서 승인했을 때만 호출된다. */
    public void confirm(FacilitySeat seat, LocalDateTime now) {
        if (status != ReservationStatus.PREVIEW) {
            throw new IllegalStateException("미리보기 상태만 확정할 수 있다: " + status);
        }
        this.seat = Objects.requireNonNull(seat);
        this.status = ReservationStatus.CONFIRMED;
        this.confirmedAt = now;
    }

    public void cancel(String reason) {
        if (status == ReservationStatus.CANCELED) {
            return;
        }
        this.status = ReservationStatus.CANCELED;
        this.canceledReason = reason;
    }

    public long hours() {
        return Duration.between(startAt, endAt).toHours();
    }

    public Long getId() { return id; }
    public Facility getFacility() { return facility; }
    public Household getHousehold() { return household; }
    public FacilitySeat getSeat() { return seat; }
    public LocalDateTime getStartAt() { return startAt; }
    public LocalDateTime getEndAt() { return endAt; }
    public ReservationStatus getStatus() { return status; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public String getCanceledReason() { return canceledReason; }
}
