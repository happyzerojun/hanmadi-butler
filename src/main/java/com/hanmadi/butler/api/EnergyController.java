package com.hanmadi.butler.api;

import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.domain.energy.EnergyQueryService;
import com.hanmadi.butler.domain.energy.EnergyQueryService.EnergyUsageResult;
import com.hanmadi.butler.domain.energy.EnergyType;

/** 에너지 조회(도구와 같은 로직). 세대는 헤더로 고정(데모: 인증 생략, 설계 4장). */
@RestController
@RequestMapping("/api/energy")
public class EnergyController {

    private final EnergyQueryService energy;

    public EnergyController(EnergyQueryService energy) {
        this.energy = energy;
    }

    @GetMapping("/usage")
    public EnergyUsageResult usage(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                                   @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                   @RequestParam(defaultValue = "ELECTRICITY") EnergyType type) {
        return energy.usage(householdId, month, type);
    }
}
