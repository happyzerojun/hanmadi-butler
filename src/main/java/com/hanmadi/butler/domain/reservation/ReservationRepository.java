package com.hanmadi.butler.domain.reservation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.hanmadi.butler.domain.complex.Household;

import jakarta.persistence.LockModeType;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r where r.id = :id")
    Optional<Reservation> findByIdForUpdate(Long id);

    @Query("""
            select r from Reservation r
            where r.household = :household and r.facility = :facility and r.status = 'CONFIRMED'
              and r.startAt < :to and r.endAt > :from
            """)
    List<Reservation> findConfirmedOverlapping(Household household, Facility facility, LocalDateTime from,
                                               LocalDateTime to);

    @Query("""
            select r from Reservation r
            where r.household = :household and r.facility = :facility and r.status = 'CONFIRMED'
              and r.startAt >= :dayStart and r.startAt < :dayEnd
            """)
    List<Reservation> findConfirmedOnDay(Household household, Facility facility, LocalDateTime dayStart,
                                         LocalDateTime dayEnd);

    long countByStatus(ReservationStatus status);
}
