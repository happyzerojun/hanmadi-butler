package com.hanmadi.butler.domain.energy;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.hanmadi.butler.domain.complex.Household;

public interface EnergyUsageRepository extends JpaRepository<EnergyUsage, Long> {

    Optional<EnergyUsage> findByHouseholdAndMonthAndType(Household household, String month, EnergyType type);

    List<EnergyUsage> findByHouseholdAndTypeOrderByMonth(Household household, EnergyType type);
}
