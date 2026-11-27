package com.hanmadi.butler.domain.energy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hanmadi.butler.domain.complex.Household;
import com.hanmadi.butler.domain.complex.HouseholdRepository;

/**
 * get_energy_usage 도구의 본체(FR-04). 숫자는 전부 여기서 계산한다. LLM은 이 결과를 설명만 한다.
 * 비교 기준은 전월 대비, 유사 면적대 평균 대비 두 가지(결정 Q6). 비율은 정수 %로 반올림(HALF_UP)해서
 * 도구가 확정한다. 모델이 "약 42%"를 스스로 계산하지 않게 하기 위해서다.
 */
@Service
public class EnergyQueryService {

    private final HouseholdRepository households;
    private final EnergyUsageRepository usages;
    private final EnergyPeerAvgRepository peers;

    public EnergyQueryService(HouseholdRepository households, EnergyUsageRepository usages,
                              EnergyPeerAvgRepository peers) {
        this.households = households;
        this.usages = usages;
        this.peers = peers;
    }

    /** 12개월 그래프 한 칸(결정 Q7). */
    public record MonthPoint(String month, BigDecimal value, BigDecimal peerValue) {
    }

    /**
     * @param vsPrevMonthPct 전월 대비 증감(%). 전월 데이터가 없으면 null
     * @param vsPeerPct      유사 면적대 평균 대비(%). 평균 데이터가 없으면 null
     */
    public record EnergyUsageResult(String month, EnergyType type, String typeKorean, BigDecimal value, String unit,
                                    String prevMonth, BigDecimal prevValue, Integer vsPrevMonthPct,
                                    String peerAreaBand, BigDecimal peerValue, Integer vsPeerPct,
                                    List<MonthPoint> series) {
    }

    public static class NoDataException extends RuntimeException {
        public NoDataException(String message) {
            super(message);
        }
    }

    @Transactional(readOnly = true, noRollbackFor = NoDataException.class)
    public EnergyUsageResult usage(Long householdId, YearMonth month, EnergyType type) {
        Household h = households.findById(householdId)
                .orElseThrow(() -> new NoDataException("세대를 찾지 못했다: " + householdId));
        List<EnergyUsage> all = usages.findByHouseholdAndTypeOrderByMonth(h, type);
        Map<String, EnergyUsage> byMonth = all.stream()
                .collect(Collectors.toMap(EnergyUsage::getMonth, Function.identity()));

        EnergyUsage cur = byMonth.get(month.toString());
        if (cur == null) {
            throw new NoDataException(month + " " + type.korean() + " 사용량 데이터가 없다");
        }
        String prevMonth = month.minusMonths(1).toString();
        EnergyUsage prev = byMonth.get(prevMonth);
        BigDecimal peerValue = peers.findByComplexAndAreaBandAndMonthAndType(h.getComplex(), h.getAreaBand(),
                month.toString(), type).map(EnergyPeerAvg::getValue).orElse(null);

        List<MonthPoint> series = new ArrayList<>();
        for (EnergyUsage u : all) {
            if (YearMonth.parse(u.getMonth()).isAfter(month)) {
                continue;
            }
            BigDecimal p = peers.findByComplexAndAreaBandAndMonthAndType(h.getComplex(), h.getAreaBand(),
                    u.getMonth(), type).map(EnergyPeerAvg::getValue).orElse(null);
            series.add(new MonthPoint(u.getMonth(), strip(u.getValue()), strip(p)));
        }
        if (series.size() > 12) {
            series = series.subList(series.size() - 12, series.size());
        }

        return new EnergyUsageResult(month.toString(), type, type.korean(), strip(cur.getValue()), cur.getUnit(),
                prev == null ? null : prevMonth, prev == null ? null : strip(prev.getValue()),
                prev == null ? null : pct(cur.getValue(), prev.getValue()),
                h.getAreaBand(), strip(peerValue), peerValue == null ? null : pct(cur.getValue(), peerValue),
                List.copyOf(series));
    }

    /** (현재 - 기준) / 기준 × 100, 정수 반올림. 기준이 0이면 null. */
    static Integer pct(BigDecimal current, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return null;
        }
        return current.subtract(base).multiply(BigDecimal.valueOf(100))
                .divide(base, 0, RoundingMode.HALF_UP).intValueExact();
    }

    private static BigDecimal strip(BigDecimal v) {
        if (v == null) {
            return null;
        }
        BigDecimal s = v.stripTrailingZeros();
        return s.scale() < 0 ? s.setScale(0) : s;
    }
}
