package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.eval.EvalQuestionRepository;
import com.hanmadi.butler.core.ingest.DocRepository;
import com.hanmadi.butler.core.ingest.DocType;
import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.domain.complex.HouseholdRepository;
import com.hanmadi.butler.domain.energy.EnergyPeerAvgRepository;
import com.hanmadi.butler.domain.energy.EnergyType;
import com.hanmadi.butler.domain.energy.EnergyUsageRepository;
import com.hanmadi.butler.domain.reservation.BookingType;
import com.hanmadi.butler.domain.reservation.FacilityRepository;
import com.hanmadi.butler.domain.reservation.FacilitySeatRepository;

@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class DemoResetIntegrationTest {

    @Autowired DemoResetService reset;
    @Autowired HouseholdRepository households;
    @Autowired FacilityRepository facilities;
    @Autowired FacilitySeatRepository seats;
    @Autowired DocRepository docs;
    @Autowired EnergyUsageRepository usages;
    @Autowired EnergyPeerAvgRepository peers;
    @Autowired EvalQuestionRepository questions;

    @Test
    @Transactional
    void 시드를_적재하면_데모_시작_상태가_된다() {
        var summary = reset.reset();

        assertThat(summary.complexId()).isEqualTo(1L);
        assertThat(summary.householdId()).isEqualTo(1L);
        assertThat(summary.documents()).isEqualTo(10);
        assertThat(summary.energyMonths()).isEqualTo(12);
        assertThat(summary.testQuestions()).isEqualTo(20);
        assertThat(summary.devQuestions()).isEqualTo(22);
        assertThat(summary.dev2Questions()).isEqualTo(20);
        assertThat(summary.dev3Questions()).isEqualTo(20);

        var h = households.findByDongAndHo("101", "1203").orElseThrow();
        assertThat(h.getAreaBand()).isEqualTo("84");

        var readingRoom = facilities.findByName("독서실").orElseThrow();
        assertThat(readingRoom.getBookingType()).isEqualTo(BookingType.HOURLY);
        assertThat(readingRoom.getMaxHoursPerBooking()).isEqualTo(4);
        assertThat(readingRoom.getMaxHoursPerDay()).isEqualTo(8);
        assertThat(readingRoom.getAdvanceDays()).isEqualTo(14);
        assertThat(seats.findByFacilityOrderBySeatNo(readingRoom)).hasSize(20);
        assertThat(facilities.findByName("피트니스").orElseThrow().getBookingType()).isEqualTo(BookingType.NONE);
        assertThat(facilities.findByName("게스트룸").orElseThrow().getBookingType()).isEqualTo(BookingType.NIGHTLY);

        var allDocs = docs.findByComplexIdOrderByDocNo(1L);
        assertThat(allDocs).extracting(d -> d.getDocNo() + ":" + d.getDocType()).containsExactly(
                "01:RULE", "02:RULE", "03:RULE", "04:RULE",
                "05:NOTICE", "06:NOTICE", "07:NOTICE",
                "08:GUIDE", "09:GUIDE", "10:GUIDE");
        assertThat(allDocs.get(5).getTitle()).isEqualTo("[공지] 승강기 정기 점검 안내 (가상 공지)");
        assertThat(allDocs).allSatisfy(d -> assertThat(d.getBody()).doesNotContain("\r"));

        var nov = usages.findByHouseholdAndMonthAndType(h, "2026-11", EnergyType.ELECTRICITY).orElseThrow();
        assertThat(nov.getValue()).isEqualByComparingTo(new BigDecimal("340"));
        assertThat(nov.getUnit()).isEqualTo("kWh");
        assertThat(usages.findByHouseholdAndTypeOrderByMonth(h, EnergyType.GAS)).hasSize(12);
        var peerNov = peers.findByComplexAndAreaBandAndMonthAndType(h.getComplex(), "84", "2026-11",
                EnergyType.ELECTRICITY).orElseThrow();
        assertThat(peerNov.getValue()).isEqualByComparingTo(new BigDecimal("240"));

        assertThat(questions.findBySplitOrderById(Split.TEST)).hasSize(20);
        var q7 = questions.findByCode("Q7").orElseThrow();
        assertThat(q7.getExpectedKind()).isEqualTo(ExpectedKind.DOC);
        assertThat(q7.getExpectedDocNo()).isEqualTo("06");
        assertThat(questions.findByCode("Q16").orElseThrow().getExpectedKind()).isEqualTo(ExpectedKind.NOT_FOUND);
        assertThat(questions.findByCode("Q20").orElseThrow().getExpectedKind()).isEqualTo(ExpectedKind.TOOL);
        assertThat(questions.findByCode("D10").orElseThrow().getSplit()).isEqualTo(Split.DEV);
    }

    @Test
    void 두_번_초기화해도_같은_상태다() {
        reset.reset();
        var second = reset.reset();
        assertThat(second.householdId()).isEqualTo(1L);
        assertThat(docs.count()).isEqualTo(10);
        assertThat(usages.count()).isEqualTo(36);
        assertThat(peers.count()).isEqualTo(36);
        assertThat(questions.findBySplitOrderById(Split.TEST).size()
                + questions.findBySplitOrderById(Split.DEV).size()).isEqualTo(42);
    }
}
