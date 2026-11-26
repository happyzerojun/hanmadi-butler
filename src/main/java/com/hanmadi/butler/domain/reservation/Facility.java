package com.hanmadi.butler.domain.reservation;

import java.time.LocalTime;

import com.hanmadi.butler.domain.complex.Complex;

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

/** 커뮤니티 시설. 규칙 값은 시드(04 문서)에서 적재하고, 검사는 서비스 코드가 한다. */
@Entity
@Table(name = "facility")
public class Facility {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "complex_id", nullable = false)
    private Complex complex;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "booking_type", nullable = false, length = 10)
    private BookingType bookingType;

    @Column(name = "open_time")
    private LocalTime openTime;

    @Column(name = "close_time")
    private LocalTime closeTime;

    @Column(name = "seat_count")
    private Integer seatCount;

    @Column(name = "max_hours_per_booking")
    private Integer maxHoursPerBooking;

    @Column(name = "max_hours_per_day")
    private Integer maxHoursPerDay;

    @Column(name = "advance_days")
    private Integer advanceDays;

    @Column(name = "max_nights_per_month")
    private Integer maxNightsPerMonth;

    protected Facility() {
    }

    /** 시간 단위 예약 시설(독서실). */
    public static Facility hourly(Complex complex, String name, LocalTime open, LocalTime close, int seatCount,
                                  int maxHoursPerBooking, int maxHoursPerDay, int advanceDays) {
        Facility f = new Facility();
        f.complex = complex;
        f.name = name;
        f.bookingType = BookingType.HOURLY;
        f.openTime = open;
        f.closeTime = close;
        f.seatCount = seatCount;
        f.maxHoursPerBooking = maxHoursPerBooking;
        f.maxHoursPerDay = maxHoursPerDay;
        f.advanceDays = advanceDays;
        return f;
    }

    /** 예약을 실행하지 않는 시설. 피트니스는 예약 없음, 게스트룸은 설계 D6에 따라 문서 답변만. */
    public static Facility notReservable(Complex complex, String name, BookingType type,
                                         LocalTime open, LocalTime close, Integer maxNightsPerMonth) {
        if (type == BookingType.HOURLY) {
            throw new IllegalArgumentException("HOURLY 시설은 hourly()로 만든다");
        }
        Facility f = new Facility();
        f.complex = complex;
        f.name = name;
        f.bookingType = type;
        f.openTime = open;
        f.closeTime = close;
        f.maxNightsPerMonth = maxNightsPerMonth;
        return f;
    }

    public boolean isHourlyReservable() { return bookingType == BookingType.HOURLY; }

    public Long getId() { return id; }
    public Complex getComplex() { return complex; }
    public String getName() { return name; }
    public BookingType getBookingType() { return bookingType; }
    public LocalTime getOpenTime() { return openTime; }
    public LocalTime getCloseTime() { return closeTime; }
    public Integer getSeatCount() { return seatCount; }
    public Integer getMaxHoursPerBooking() { return maxHoursPerBooking; }
    public Integer getMaxHoursPerDay() { return maxHoursPerDay; }
    public Integer getAdvanceDays() { return advanceDays; }
    public Integer getMaxNightsPerMonth() { return maxNightsPerMonth; }
}
