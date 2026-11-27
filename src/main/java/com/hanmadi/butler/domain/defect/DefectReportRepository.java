package com.hanmadi.butler.domain.defect;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface DefectReportRepository extends JpaRepository<DefectReport, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DefectReport d where d.id = :id")
    Optional<DefectReport> findByIdForUpdate(Long id);

    long countByStatus(DefectReport.Status status);
}
