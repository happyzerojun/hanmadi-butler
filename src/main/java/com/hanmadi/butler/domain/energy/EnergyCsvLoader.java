package com.hanmadi.butler.domain.energy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.domain.complex.Household;

/**
 * 가상 에너지 CSV(EnergyMeterSource 어댑터의 시드 구현).
 * 컬럼: month, electricity_kwh, gas_m3, water_m3, peer_electricity_kwh, peer_gas_m3, peer_water_m3
 */
@Component
public class EnergyCsvLoader {

    static final String HEADER =
            "month,electricity_kwh,gas_m3,water_m3,peer_electricity_kwh,peer_gas_m3,peer_water_m3";
    private static final EnergyType[] ORDER = {EnergyType.ELECTRICITY, EnergyType.GAS, EnergyType.WATER};

    private final EnergyUsageRepository usages;
    private final EnergyPeerAvgRepository peers;

    public EnergyCsvLoader(EnergyUsageRepository usages, EnergyPeerAvgRepository peers) {
        this.usages = usages;
        this.peers = peers;
    }

    /** @return 적재한 월 수 */
    public int load(Path csv, Household household) {
        List<String> lines;
        try {
            lines = Files.readAllLines(csv, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("에너지 CSV를 읽지 못했다: " + csv.toAbsolutePath(), e);
        }
        if (lines.isEmpty() || !lines.get(0).strip().equals(HEADER)) {
            throw new IllegalStateException("에너지 CSV 헤더가 예상과 다르다: " + csv);
        }
        int months = 0;
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            String[] c = line.strip().split(",");
            if (c.length != 7) {
                throw new IllegalStateException("에너지 CSV 열 수가 7이 아니다: " + line);
            }
            String month = c[0];
            for (int i = 0; i < ORDER.length; i++) {
                usages.save(new EnergyUsage(household, month, ORDER[i], new BigDecimal(c[1 + i])));
                peers.save(new EnergyPeerAvg(household.getComplex(), household.getAreaBand(), month, ORDER[i],
                        new BigDecimal(c[4 + i])));
            }
            months++;
        }
        return months;
    }
}
