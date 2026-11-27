package com.hanmadi.butler.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

import com.hanmadi.butler.domain.energy.EnergyRequestParser;
import com.hanmadi.butler.domain.energy.EnergyType;
import com.hanmadi.butler.domain.reservation.ReservationRequestParser;

/** 데모 기준일 2026-11-30(월) 기준 해석. */
class RequestParserTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    final ReservationRequestParser rp = new ReservationRequestParser();
    final EnergyRequestParser ep = new EnergyRequestParser();

    @Test
    void 장면C_문장() {
        var p = rp.parse("토요일 오후 2시에 독서실 3시간 잡아줘", TODAY);
        assertThat(p.complete()).isTrue();
        assertThat(p.facility()).isEqualTo("독서실");
        assertThat(p.date()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(p.start()).isEqualTo(LocalTime.of(14, 0));
        assertThat(p.hours()).isEqualTo(3);
    }

    @Test
    void 날짜_표현() {
        assertThat(rp.parse("내일 10시 독서실 2시간 잡아줘", TODAY).date()).isEqualTo(TODAY.plusDays(1));
        assertThat(rp.parse("다음 주 화요일 저녁 7시 독서실 2시간", TODAY).date()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(rp.parse("이번 주 수요일", TODAY).date()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(rp.parse("12월 10일", TODAY).date()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(rp.parse("월요일", TODAY).date()).isEqualTo(TODAY);
    }

    @Test
    void 시각_표현() {
        assertThat(rp.parse("오전 9시 반", TODAY).start()).isEqualTo(LocalTime.of(9, 30));
        assertThat(rp.parse("저녁 7시", TODAY).start()).isEqualTo(LocalTime.of(19, 0));
        assertThat(rp.parse("14시", TODAY).start()).isEqualTo(LocalTime.of(14, 0));
        assertThat(rp.parse("3시간", TODAY).start()).isNull();      // "3시간"은 시각이 아니다
    }

    @Test
    void 예약_요청과_규칙_질문을_구분한다() {
        assertThat(rp.isRequest("토요일 오후 2시에 독서실 3시간 잡아줘")).isTrue();
        assertThat(rp.isRequest("독서실 예약해 줘")).isTrue();
        assertThat(rp.isRequest("독서실 하루에 몇 시간까지 예약할 수 있어?")).isFalse();
        assertThat(rp.isRequest("게스트룸 취소하면 환불돼?")).isFalse();
    }

    @Test
    void 에너지_질문_판별과_월_해석() {
        YearMonth nov = YearMonth.of(2026, 11);
        assertThat(ep.isUsageQuestion("이번 달 전기 왜 많이 나왔어?")).isTrue();
        assertThat(ep.isUsageQuestion("이번 달 우리 집 전기 사용량은?")).isTrue();
        assertThat(ep.isUsageQuestion("냉장고 전기 아끼는 방법 있어?")).isFalse();
        assertThat(ep.isUsageQuestion("관리비 항목에서 개별 사용료가 뭐야?")).isFalse();
        assertThat(ep.isUsageQuestion("겨울철 적정 난방 온도 알려줘")).isFalse();

        assertThat(ep.parse("이번 달 전기", nov).month()).isEqualTo(nov);
        assertThat(ep.parse("지난달 가스", nov)).satisfies(p -> {
            assertThat(p.month()).isEqualTo(YearMonth.of(2026, 10));
            assertThat(p.type()).isEqualTo(EnergyType.GAS);
        });
        assertThat(ep.parse("지난 7월 전기", nov).month()).isEqualTo(YearMonth.of(2026, 7));
        assertThat(ep.parse("12월 전기", nov).month()).isEqualTo(YearMonth.of(2025, 12));
        assertThat(ep.parse("수도 사용량", nov).type()).isEqualTo(EnergyType.WATER);
    }

    @org.junit.jupiter.api.Test
    void 하자_접수_요청과_정보_질문을_구분한다() {
        var dp = new com.hanmadi.butler.domain.defect.DefectRequestParser();
        // 명시적 접수 요청 → AS
        assertThat(dp.isRequest("욕실 타일이 깨졌어, AS 접수해 줘")).isTrue();
        assertThat(dp.isRequest("안방 도배가 들떴어요 수리해 줘")).isTrue();
        assertThat(dp.isRequest("천장에서 물이 새요 AS 접수해 줘")).isTrue();
        assertThat(dp.isRequest("현관문 손잡이가 고장 났어요 고쳐 주세요")).isTrue();
        // 방법·비용·가능 여부를 묻는 질문형 → 문서 질의(E12)
        assertThat(dp.isRequest("벽지가 뜨면 무료로 고쳐 줘?")).isFalse();
        assertThat(dp.isRequest("하자는 어떻게 접수해?")).isFalse();
        assertThat(dp.isRequest("AS 접수는 어떻게 해?")).isFalse();
        // 정보 질문 + 명시적 요청이 한 문장에 있으면 AS(E12b)
        assertThat(dp.isRequest("언제 와 줄 수 있어? 타일 고쳐 줘")).isTrue();
        assertThat(dp.isRequest("욕실 타일 깨졌는데 접수해 줄래?")).isTrue();
        assertThat(dp.isRequest("벽지가 들떴는데 언제 와 줄 수 있어? AS 신청해 주세요")).isTrue();
    }
}
