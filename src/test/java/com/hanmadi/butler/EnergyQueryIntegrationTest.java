package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.YearMonth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.domain.energy.EnergyQueryService;
import com.hanmadi.butler.domain.energy.EnergyQueryService.NoDataException;
import com.hanmadi.butler.domain.energy.EnergyType;

/** 영상 장면 B의 숫자(340kWh, 전월 대비 +42%, 유사 면적대 대비 +42%)가 도구에서 나오는지. */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class EnergyQueryIntegrationTest {

    @Autowired DemoResetService reset;
    @Autowired EnergyQueryService energy;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void 이번_달_전기는_340kWh_전월_대비_42퍼센트_유사_면적대_대비_42퍼센트() {
        var r = energy.usage(1L, YearMonth.of(2026, 11), EnergyType.ELECTRICITY);
        assertThat(r.value()).isEqualByComparingTo("340");
        assertThat(r.unit()).isEqualTo("kWh");
        assertThat(r.prevMonth()).isEqualTo("2026-10");
        assertThat(r.prevValue()).isEqualByComparingTo("240");
        assertThat(r.vsPrevMonthPct()).isEqualTo(42);   // 41.67 → 42
        assertThat(r.peerAreaBand()).isEqualTo("84");
        assertThat(r.peerValue()).isEqualByComparingTo("240");
        assertThat(r.vsPeerPct()).isEqualTo(42);
        assertThat(r.series()).hasSize(12);
        assertThat(r.series().get(0).month()).isEqualTo("2025-12");
        assertThat(r.series().get(11).value()).isEqualByComparingTo("340");
        assertThat(r.series().get(11).peerValue()).isEqualByComparingTo("240");
    }

    @Test
    void 지난_7월_전기는_330kWh() {
        var r = energy.usage(1L, YearMonth.of(2026, 7), EnergyType.ELECTRICITY);
        assertThat(r.value()).isEqualByComparingTo("330");
        assertThat(r.vsPrevMonthPct()).isEqualTo(3);    // 330/320 = 3.125%
        assertThat(r.vsPeerPct()).isEqualTo(10);        // 330/300
        assertThat(r.series()).hasSize(8);              // 2025-12 ~ 2026-07
    }

    @Test
    void 가스와_수도도_같은_규칙으로_계산한다() {
        var gas = energy.usage(1L, YearMonth.of(2026, 11), EnergyType.GAS);
        assertThat(gas.value()).isEqualByComparingTo("42");
        assertThat(gas.unit()).isEqualTo("m3");
        assertThat(gas.vsPrevMonthPct()).isEqualTo(50);  // 42/28
        assertThat(gas.vsPeerPct()).isEqualTo(11);       // 42/38 = 10.53%
        var water = energy.usage(1L, YearMonth.of(2026, 11), EnergyType.WATER);
        assertThat(water.vsPrevMonthPct()).isZero();
        assertThat(water.vsPeerPct()).isZero();
    }

    @Test
    void 첫_달은_전월_비교가_없다() {
        var r = energy.usage(1L, YearMonth.of(2025, 12), EnergyType.ELECTRICITY);
        assertThat(r.prevMonth()).isNull();
        assertThat(r.vsPrevMonthPct()).isNull();
        assertThat(r.vsPeerPct()).isEqualTo(2);         // 245/240 = 2.08%
    }

    @Test
    void 데이터가_없는_달은_예외로_알린다() {
        assertThatThrownBy(() -> energy.usage(1L, YearMonth.of(2026, 12), EnergyType.ELECTRICITY))
                .isInstanceOf(NoDataException.class);
    }

    @Test
    void 비율_반올림은_HALF_UP_정수다() {
        assertThat(energy.usage(1L, YearMonth.of(2026, 11), EnergyType.ELECTRICITY).vsPrevMonthPct())
                .isEqualTo(new BigDecimal("41.666").setScale(0, java.math.RoundingMode.HALF_UP).intValue());
    }
}
