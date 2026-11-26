package com.hanmadi.butler.domain.reservation;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FacilitySeatRepository extends JpaRepository<FacilitySeat, Long> {

    List<FacilitySeat> findByFacilityOrderBySeatNo(Facility facility);
}
