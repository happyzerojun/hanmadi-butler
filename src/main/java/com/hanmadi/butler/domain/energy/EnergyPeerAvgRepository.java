package com.hanmadi.butler.domain.energy;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.hanmadi.butler.domain.complex.Complex;

public interface EnergyPeerAvgRepository extends JpaRepository<EnergyPeerAvg, Long> {

    Optional<EnergyPeerAvg> findByComplexAndAreaBandAndMonthAndType(Complex complex, String areaBand, String month,
                                                                     EnergyType type);
}
