package com.hanmadi.butler.domain.complex;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import com.hanmadi.butler.domain.reservation.BookingType;

/** seed/complex.json 구조. */
public record ComplexSeed(ComplexPart complex, HouseholdPart demoHousehold, List<FacilityPart> facilities) {

    public record ComplexPart(String name, int householdCount) {
    }

    public record HouseholdPart(String dong, String ho, BigDecimal areaM2, String areaBand) {
    }

    public record FacilityPart(String name, BookingType bookingType, LocalTime openTime, LocalTime closeTime,
                               Integer seatCount, Integer maxHoursPerBooking, Integer maxHoursPerDay,
                               Integer advanceDays, Integer maxNightsPerMonth) {
    }
}
