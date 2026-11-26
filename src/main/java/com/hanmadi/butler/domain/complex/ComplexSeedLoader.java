package com.hanmadi.butler.domain.complex;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.domain.complex.ComplexSeed.FacilityPart;
import com.hanmadi.butler.domain.reservation.BookingType;
import com.hanmadi.butler.domain.reservation.Facility;
import com.hanmadi.butler.domain.reservation.FacilityRepository;
import com.hanmadi.butler.domain.reservation.FacilitySeat;
import com.hanmadi.butler.domain.reservation.FacilitySeatRepository;

/** 가상 단지·데모 세대·시설·좌석을 적재한다. */
@Component
public class ComplexSeedLoader {

    private final ObjectMapper objectMapper;
    private final ComplexRepository complexes;
    private final HouseholdRepository households;
    private final FacilityRepository facilities;
    private final FacilitySeatRepository seats;

    public ComplexSeedLoader(ObjectMapper objectMapper, ComplexRepository complexes, HouseholdRepository households,
                             FacilityRepository facilities, FacilitySeatRepository seats) {
        this.objectMapper = objectMapper.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        this.complexes = complexes;
        this.households = households;
        this.facilities = facilities;
        this.seats = seats;
    }

    public record Loaded(Complex complex, Household demoHousehold) {
    }

    public Loaded load(Path complexFile) {
        ComplexSeed seed;
        try {
            seed = objectMapper.readValue(complexFile.toFile(), ComplexSeed.class);
        } catch (IOException e) {
            throw new UncheckedIOException("단지 시드를 읽지 못했다: " + complexFile.toAbsolutePath(), e);
        }
        Complex complex = complexes.save(new Complex(seed.complex().name(), seed.complex().householdCount()));
        var h = seed.demoHousehold();
        Household household = households.save(new Household(complex, h.dong(), h.ho(), h.areaM2(), h.areaBand()));
        for (FacilityPart f : seed.facilities()) {
            saveFacility(complex, f);
        }
        return new Loaded(complex, household);
    }

    private void saveFacility(Complex complex, FacilityPart f) {
        if (f.bookingType() == BookingType.HOURLY) {
            Facility facility = facilities.save(Facility.hourly(complex, f.name(), f.openTime(), f.closeTime(),
                    f.seatCount(), f.maxHoursPerBooking(), f.maxHoursPerDay(), f.advanceDays()));
            for (int no = 1; no <= f.seatCount(); no++) {
                seats.save(new FacilitySeat(facility, no));
            }
        } else {
            facilities.save(Facility.notReservable(complex, f.name(), f.bookingType(), f.openTime(), f.closeTime(),
                    f.maxNightsPerMonth()));
        }
    }
}
