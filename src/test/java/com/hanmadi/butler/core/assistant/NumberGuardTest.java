package com.hanmadi.butler.core.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.hanmadi.butler.core.assistant.AssistantModels.Citation;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberMatch;

class NumberGuardTest {

    private final NumberGuard guard = new NumberGuard();

    @Test
    void 숫자마다_출처_라벨을_돌려준다() {
        var ev = List.of(Evidence.question("이번 달 전기 왜 많이 나왔어?"),
                Evidence.tool("get_energy_usage · 2026-11 electricity_kwh", "340 340kWh"),
                Evidence.tool("get_energy_usage · 전월 대비 증감률", "42 42%"),
                Evidence.draft("11월 전기 사용량은 340kWh예요. 전월보다 42% 늘었어요."));
        var c = guard.check("전기 사용량은 340kWh이고 전월보다 42% 늘었어요.", ev);

        assertThat(c.passed()).isTrue();
        assertThat(c.matches()).extracting(NumberMatch::token, NumberMatch::sourceLabel).containsExactly(
                org.assertj.core.groups.Tuple.tuple("340kWh", "get_energy_usage · 2026-11 electricity_kwh"),
                org.assertj.core.groups.Tuple.tuple("42%", "get_energy_usage · 전월 대비 증감률"));
    }

    @Test
    void 같은_숫자가_여럿이면_도구_인용_질문_초안_순으로_고른다() {
        var cit = new Citation("06", "[공지] 승강기 정기 점검 안내 (가상 공지)", null,
                "- 일시: 2026년 12월 8일(화) 오전 10시 ~ 오후 3시\n- 대상: 102동 1·2호기", 0, 1.0);
        var ev = new java.util.ArrayList<Evidence>();
        ev.add(Evidence.draft("12월 8일 오전 10시예요."));
        ev.add(Evidence.question("12월 8일에 점검 있어?"));
        ev.addAll(Evidence.citation(cit));
        var c = guard.check("12월 8일 오전 10시예요.", ev);

        assertThat(c.matches()).extracting(NumberMatch::sourceLabel)
                .containsExactly("공지 06 · 일시", "공지 06 · 일시", "공지 06 · 일시");
        assertThat(guard.check("102동", ev).matches().get(0).sourceLabel()).isEqualTo("공지 06 · 대상");
        assertThat(guard.check("12월", List.of(Evidence.draft("12월"), Evidence.question("12월")))
                .matches().get(0).sourceLabel()).isEqualTo("질문");
    }

    @Test
    void 근거에_없는_숫자는_불일치로_표시한다() {
        var ev = List.of(Evidence.tool("get_energy_usage · 전월 대비 증감률", "42 42%"));
        var c = guard.check("전월보다 52% 늘었어요.", ev);

        assertThat(c.passed()).isFalse();
        assertThat(c.mismatches()).containsExactly("52%");
        assertThat(c.matches()).containsExactly(new NumberMatch("52%", false, null));
    }

    @Test
    void 요일이_근거와_다르면_불일치다() {
        var ev = List.of(new Evidence(Evidence.Kind.CITATION, "공지 07 · 비닐류", "- 비닐류: 매주 수요일"));

        var wrong = guard.check("비닐은 매주 목요일에 버려요.", ev);
        assertThat(wrong.passed()).isFalse();
        assertThat(wrong.mismatches()).containsExactly("목요일");
        assertThat(wrong.matches()).containsExactly(new NumberMatch("목요일", false, null, "요일"));

        var right = guard.check("비닐은 매주 수요일에 버려요.", ev);
        assertThat(right.passed()).isTrue();
        assertThat(right.matches()).containsExactly(new NumberMatch("수요일", true, "공지 07 · 비닐류", "요일"));
    }

    @Test
    void 날짜_뒤_괄호_요일도_검사한다() {
        var ev = List.of(Evidence.tool("reserve_facility · 날짜", "12월 5일(토)"));
        assertThat(guard.check("12월 5일(토)에 예약할까요?", ev).passed()).isTrue();
        assertThat(guard.check("12월 5일(일)에 예약할까요?", ev).mismatches()).containsExactly("(일)");
        // 근거가 "토요일"이면 답의 "(토)"도 통과
        assertThat(guard.check("12월 12일(토)", List.of(Evidence.question("토요일 12일에 물 끊겨? 12월"))).passed()).isTrue();
    }

    @Test
    void 근거에_없는_시설_이름은_불일치다() {
        var g = new NumberGuard(List.of(List.of("독서실"), List.of("피트니스", "헬스장", "헬스"), List.of("게스트룸"),
                List.of("지하주차장"), List.of("주차장"), List.of("수영장")));
        var ev = List.of(new Evidence(Evidence.Kind.CITATION, "문서 04 · 운영 시간", "피트니스 운영 시간: 오전 6시 ~ 오후 10시"));

        assertThat(g.check("헬스장은 오후 10시에 닫아요.", ev).passed()).isTrue();          // 다른 이름이어도 같은 시설
        var bad = g.check("게스트룸은 오후 10시에 닫아요.", ev);
        assertThat(bad.passed()).isFalse();
        assertThat(bad.mismatches()).containsExactly("게스트룸");
        assertThat(g.check("수영장도 오후 10시까지예요.", ev).mismatches()).containsExactly("수영장");
        // "지하주차장"은 한 번만 센다(안의 "주차장"을 따로 세지 않음)
        var park = g.check("지하주차장", List.of(Evidence.question("지하주차장 도장 공사")));
        assertThat(park.matches()).extracting(NumberMatch::token).containsExactly("지하주차장");
    }

    @Test
    void 동과_호기도_근거와_같아야_한다() {
        var ev = List.of(new Evidence(Evidence.Kind.CITATION, "공지 06 · 대상", "- 대상: 102동 1·2호기"));
        assertThat(guard.check("102동 1호기와 2호기를 점검해요.", ev).passed()).isTrue();
        assertThat(guard.check("103동을 점검해요.", ev).mismatches()).containsExactly("103동");
        assertThat(guard.check("102동 3호기를 점검해요.", ev).mismatches()).containsExactly("3호기");
        assertThat(guard.check("102동 1·2호기를 점검해요.", ev).passed()).isTrue();
    }

    @Test
    void 같은_숫자가_두_번_나와도_답에_나온_순서대로_돌려준다() {
        var ev = List.of(Evidence.tool("t · 전월", "240 240kWh"), Evidence.tool("t · 증감", "42 42%"),
                Evidence.tool("t · 이번 달", "340 340kWh"));
        var c = guard.check("340kWh, 전월 240kWh보다 42%, 평균 240kWh보다 42%", ev);
        assertThat(c.matches()).extracting(NumberMatch::token)
                .containsExactly("340kWh", "240kWh", "42%", "240kWh", "42%");
    }

    @Test
    void 시각은_한_덩어리로_보고_같은_숫자는_같은_근거_줄에_붙인다() {
        var ev = List.of(Evidence.tool("reserve_facility · 시간", "14:00~18:00"));
        var c = guard.check("14:00~18:00, 4시간", List.of(Evidence.tool("reserve_facility · 시간", "14:00~18:00"),
                Evidence.tool("reserve_facility · 길이", "4시간")));
        assertThat(c.matches()).extracting(NumberMatch::token).containsExactly("14:00", "18:00", "4시간");
        assertThat(guard.check("15:00", ev).passed()).isFalse();
        // 공지 06 일시 줄의 "10시"가 다른 문서(02)의 "오후 10시"로 붙지 않는다
        var notice = new Citation("06", "[공지] 승강기", null, "- 일시: 2026년 12월 8일(화) 오전 10시 ~ 오후 3시", 0, 1);
        var noise = new Citation("02", "층간소음", "주의 시간", "- 오후 10시부터 오전 7시까지", -1, 1);
        var e2 = new java.util.ArrayList<Evidence>(Evidence.citation(notice));
        e2.addAll(Evidence.citation(noise));
        assertThat(guard.check("12월 8일 오전 10시 ~ 오후 3시", e2).matches()).extracting(NumberMatch::sourceLabel)
                .containsOnly("공지 06 · 일시");
    }
}
