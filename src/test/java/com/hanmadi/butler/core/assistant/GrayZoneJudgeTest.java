package com.hanmadi.butler.core.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.hanmadi.butler.core.llm.LlmClient;
import com.hanmadi.butler.core.llm.LlmModels.LlmResponse;
import com.hanmadi.butler.core.llm.LlmModels.LlmUnavailableException;
import com.hanmadi.butler.core.llm.LlmModels.Source;
import com.hanmadi.butler.core.search.AnswerabilityGate.Verdict;
import com.hanmadi.butler.core.search.ScoredChunk;

/** E10 회색지대 2차 판정: 모델은 줄 위치만 고르고, 코드는 그 줄이 실제로 있을 때만 받아들인다. */
class GrayZoneJudgeTest {

    static final List<ScoredChunk> TOP = List.of(
            new ScoredChunk(1L, 4L, "04", "커뮤니티시설 이용규칙", "피트니스", "- 운영 시간: 오전 6시 ~ 오후 10시\n- 예약 없이 자율 이용", 0, 0.9),
            new ScoredChunk(2L, 1L, "01", "관리규약", "제24조", "이사는 사전에 관리사무소에 알려야 한다.", 0, 0.8));

    static LlmClient answering(String text, AtomicInteger calls) {
        return req -> {
            calls.incrementAndGet();
            return new LlmResponse(text, "fake", Source.LIVE, "end_turn", 10, 2);
        };
    }

    static Verdict verdict(boolean answerable, double cos, double coverage) {
        return new Verdict(answerable, cos, coverage, List.of("헬스", "장"), List.of("헬스"), "");
    }

    @Test
    void 끄면_회색지대도_묻지_않는다() {
        var j = new GrayZoneJudge(answering("P1:L1", new AtomicInteger()), false, 0.80, 0.25);
        assertThat(j.isGray(verdict(false, 0.85, 0.5))).isFalse();
    }

    @Test
    void 확실한_거절과_이미_답한_질문은_대상이_아니다() {
        var j = new GrayZoneJudge(answering("P1:L1", new AtomicInteger()), true, 0.80, 0.25);
        assertThat(j.isGray(verdict(false, 0.79, 0.5))).isFalse();
        assertThat(j.isGray(verdict(false, 0.85, 0.0))).isFalse();
        assertThat(j.isGray(verdict(true, 0.85, 0.5))).isFalse();
        assertThat(j.isGray(verdict(false, 0.85, 0.33))).isTrue();
    }

    @Test
    void 모델이_고른_줄이_실제로_있으면_받아들인다() {
        var calls = new AtomicInteger();
        var j = new GrayZoneJudge(answering("P1:L1", calls), true, 0.80, 0.25);
        assertThat(j.judge("헬스장 몇 시에 문 닫아?", TOP)).isEqualTo(new GrayZoneJudge.Pick(0, 0));
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void 없는_줄_번호나_NOT_FOUND나_엉뚱한_형식은_거절을_유지한다() {
        assertThat(new GrayZoneJudge(answering("P1:L9", new AtomicInteger()), true, 0.8, 0.25).judge("q", TOP)).isNull();
        assertThat(new GrayZoneJudge(answering("P3:L1", new AtomicInteger()), true, 0.8, 0.25).judge("q", TOP)).isNull();
        assertThat(new GrayZoneJudge(answering("NOT_FOUND", new AtomicInteger()), true, 0.8, 0.25).judge("q", TOP)).isNull();
        assertThat(new GrayZoneJudge(answering("오후 10시에 닫아요", new AtomicInteger()), true, 0.8, 0.25).judge("q", TOP)).isNull();
    }

    @Test
    void 모델_응답이_없으면_거절을_유지한다() {
        LlmClient down = req -> {
            throw new LlmUnavailableException("녹화된 응답이 없다", null);
        };
        assertThat(new GrayZoneJudge(down, true, 0.8, 0.25).judge("q", TOP)).isNull();
    }

    @Test
    void 프롬프트에는_문단과_줄_번호가_들어간다() {
        String p = GrayZoneJudge.prompt("헬스장 몇 시에 문 닫아?", TOP);
        assertThat(p).contains("P1 [커뮤니티시설 이용규칙 · 피트니스]").contains("L1: - 운영 시간: 오전 6시 ~ 오후 10시")
                .contains("P2 [관리규약 · 제24조]");
    }
}
