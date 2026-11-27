package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.SearchMode;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.eval.EvalQuestion;
import com.hanmadi.butler.core.eval.EvalQuestionRepository;
import com.hanmadi.butler.core.search.AnswerabilityGate;
import com.hanmadi.butler.core.search.E5Embedder;
import com.hanmadi.butler.core.search.LineHighlighter;
import com.hanmadi.butler.core.search.HybridRetriever;
import com.hanmadi.butler.core.search.HybridRetriever.Options;
import com.hanmadi.butler.core.search.ScoredChunk;
import com.hanmadi.butler.demo.DemoResetService;

/**
 * 검색 방식 비교(평가 1단계의 예비 측정). 정식 평가 러너(FR-10)가 생기기 전까지 수치를 눈으로 확인한다.
 * 문서 순위는 청크 순위에서 같은 문서를 한 번만 센다.
 */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class RetrievalComparisonTest {

    @Autowired DemoResetService reset;
    @Autowired HybridRetriever retriever;
    @Autowired EvalQuestionRepository questions;
    @Autowired E5Embedder embedder;
    @Autowired AnswerabilityGate gate;
    @Autowired LineHighlighter highlighter;

    @Test
    void 세_가지_검색_방식을_시험_세트와_검증_세트로_비교한다() {
        assumeTrue(embedder.available(), "임베딩 모델 없음: ./gradlew downloadModel");
        reset.reset();

        // 블라인드(HOLDOUT) 문항은 출력하지 않는다(개발 중 열람 금지).
        for (Split split : new Split[] {Split.TEST, Split.DEV, Split.DEV3}) {
            List<EvalQuestion> qs = questions.findBySplitOrderById(split);
            System.out.println("\n== " + split + " ==");
            System.out.println("방식 | 동의어 | hit@1 | hit@3 | hit@5 | MRR | 근거없음 문항 1위 코사인");
            for (SearchMode mode : SearchMode.values()) {
                for (boolean syn : new boolean[] {false, true}) {
                    if (mode == SearchMode.VECTOR && syn) {
                        continue; // 벡터는 동의어 사전과 무관
                    }
                    print(split, qs, new Options(mode, syn));
                }
            }
            System.out.println("-- 문항별 하이브리드(동의어 켬): 상위 문서 / 코사인 / 게이트 / 형광펜 줄");
            int gateOk = 0;
            int gateN = 0;
            for (EvalQuestion q : qs) {
                if (q.getExpectedKind() == ExpectedKind.TOOL) {
                    continue;
                }
                var r = retriever.retrieve(1L, q.getText(), 20, Options.defaults());
                var v = gate.judge(q.getText(), r);
                boolean expectAnswer = q.getExpectedKind() == ExpectedKind.DOC;
                boolean ok = v.answerable() == expectAnswer;
                gateN++;
                if (ok) gateOk++;
                var top = r.ranked().get(0);
                int line = highlighter.bestLine(q.getText(), top.text());
                System.out.printf("%s | 정답 %s | %s | cos %.3f | 핵심어 %s 포함률 %.2f | %s %s | 형광펜: %s%n",
                        q.getCode(), q.getExpectedDocNo() == null ? "없음" : q.getExpectedDocNo(),
                        docRanking(r.ranked()).subList(0, Math.min(5, docRanking(r.ranked()).size())),
                        r.topCosine(), v.coreTerms(), v.coverage(), v.answerable() ? "답함" : "못찾음",
                        ok ? "O" : "X(" + v.reason() + ")",
                        line < 0 ? "-" : top.text().lines().toList().get(line));
            }
            System.out.printf("게이트 정확도(답할지 말지) %d/%d%n", gateOk, gateN);
        }

        var r = retriever.retrieve(1L, "102동 엘리베이터 점검 언제야?", 3, Options.defaults());
        assertThat(r.ranked().get(0).docNo()).isEqualTo("06");
        // E6 연락처 질문 재정렬: 검증 세트 D9와, 어느 세트에도 없는 새 질문 1개로 일반화 확인
        assertThat(retriever.retrieve(1L, "집에 물이 새면 어디로 연락해?", 3, Options.defaults()).ranked().get(0).docNo())
                .isEqualTo("10");
        assertThat(retriever.retrieve(1L, "가스 냄새가 나면 누구한테 연락해?", 3, Options.defaults()).ranked().get(0).docNo())
                .isEqualTo("10");
        // 근거 없음 3문항은 못 찾음, 정답 문서가 있는 문항은 답함(측정값 18/18을 회귀 테스트로 고정)
        for (String q : List.of("수영장 운영 시간 알려줘", "놀이터 이용 시간은?", "내년 관리비 인상률은?")) {
            assertThat(gate.judge(q, retriever.retrieve(1L, q, 20, Options.defaults())).answerable()).as(q).isFalse();
        }
        // E9c 구어 동의어: 줄임말·구어 질문도 근거 문서로 답한다(검증 세트 D14·D20)
        for (var c : List.of(List.of("이삿날 엘베 써도 돼?", "01"), List.of("윗집 발소리가 너무 시끄러우면 어떻게 해?", "02"))) {
            var rr = retriever.retrieve(1L, c.get(0), 20, Options.defaults());
            assertThat(gate.judge(c.get(0), rr).answerable()).as(c.get(0)).isTrue();
            assertThat(rr.ranked().get(0).docNo()).as(c.get(0)).isEqualTo(c.get(1));
        }
        // E11d 묻는 답 형식: 금액·개수를 묻는데 문서 줄에 그 값이 없으면 거절, 있으면 답함(DEV3 + 어느 세트에도 없는 질문)
        for (String q : List.of("대형 폐기물 스티커는 얼마야?", "하자 사진은 몇 장까지 올릴 수 있어?")) {
            assertThat(gate.judge(q, retriever.retrieve(1L, q, 20, Options.defaults())).answerable()).as(q).isFalse();
        }
        for (String q : List.of("게스트룸 평일 요금은 얼마야?", "피트니스에 한 번에 몇 명까지 들어갈 수 있어?")) {
            assertThat(gate.judge(q, retriever.retrieve(1L, q, 20, Options.defaults())).answerable()).as(q).isTrue();
        }
        assertThat(gate.judge("비닐은 무슨 요일에 버려?",
                retriever.retrieve(1L, "비닐은 무슨 요일에 버려?", 20, Options.defaults())).answerable()).isTrue();
    }

    @Autowired com.hanmadi.butler.core.assistant.DocsAnswerer docsAnswerer;

    /** 근거 없음 문항에 붙는 '관련 있어 보이는 문서' 링크 점검표(엉뚱한 링크가 남는지 사람이 본다). */
    @Test
    void 근거_없음_문항의_관련_문서_링크() {
        reset.reset();
        System.out.println("\n== 관련 문서 링크 점검 ==");
        for (Split split : new Split[] {Split.TEST, Split.DEV, Split.DEV3, Split.DEV2}) {
            for (EvalQuestion q : questions.findBySplitOrderById(split)) {
                if (q.getExpectedKind() != ExpectedKind.NOT_FOUND) {
                    continue;
                }
                var h = docsAnswerer.answer(1L, q.getText());
                String links = !h.notFound() ? "(답함)"
                        : h.card() == null ? "링크 없음"
                        : ((com.hanmadi.butler.core.assistant.DocsAnswerer.RelatedDocs) h.card()).docs().stream()
                                .map(c -> c.docNo() + " " + c.section()).toList().toString();
                System.out.printf("LINK | %s | %s | %s | %s%n", split, q.getCode(), q.getText(), links);
            }
        }
    }

    private void print(Split split, List<EvalQuestion> qs, Options opt) {
        int n = 0;
        int h1 = 0;
        int h3 = 0;
        int h5 = 0;
        double mrr = 0;
        List<String> notFoundCos = new ArrayList<>();
        for (EvalQuestion q : qs) {
            var r = retriever.retrieve(1L, q.getText(), 20, opt);
            if (q.getExpectedKind() == ExpectedKind.NOT_FOUND) {
                notFoundCos.add(String.format("%s:%.3f", q.getCode(), r.topCosine()));
                continue;
            }
            if (q.getExpectedKind() != ExpectedKind.DOC) {
                continue;
            }
            n++;
            int rank = docRanking(r.ranked()).indexOf(q.getExpectedDocNo()) + 1;
            if (rank == 1) h1++;
            if (rank >= 1 && rank <= 3) h3++;
            if (rank >= 1 && rank <= 5) h5++;
            if (rank >= 1) mrr += 1.0 / rank;
        }
        System.out.printf("%s | %s | %d/%d | %d/%d | %d/%d | %.3f | %s%n", opt.mode(), opt.useSynonyms() ? "켬" : "끔",
                h1, n, h3, n, h5, n, mrr / n, opt.mode() == SearchMode.BM25 ? "-" : notFoundCos);
    }

    private static List<String> docRanking(List<ScoredChunk> chunks) {
        return new ArrayList<>(new LinkedHashSet<>(chunks.stream().map(ScoredChunk::docNo).toList()));
    }
}
