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
}
