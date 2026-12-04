package com.hanmadi.butler.core.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class LineHighlighterTest {

    static class CountingEmbedder extends E5Embedder {
        final AtomicInteger queries = new AtomicInteger();
        final ConcurrentHashMap<String, AtomicInteger> passages = new ConcurrentHashMap<>();

        CountingEmbedder() {
            super(null);
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public float[] embedQuery(String text) {
            queries.incrementAndGet();
            return vector(text);
        }

        @Override
        public float[][] embedPassages(List<String> texts) {
            return texts.stream().map(text -> {
                passages.computeIfAbsent(text, key -> new AtomicInteger()).incrementAndGet();
                return vector(text);
            }).toArray(float[][]::new);
        }

        private static float[] vector(String text) {
            return text.startsWith("첫") ? new float[] {1, 0} : new float[] {0, 1};
        }
    }

    @Test
    void 같은_줄은_재사용하되_질문은_매번_계산한다() {
        var embedder = new CountingEmbedder();
        var highlighter = new LineHighlighter(null, null, embedder);

        assertThat(highlighter.bestLine("첫 질문", "첫 줄\n둘째 줄")).isZero();
        assertThat(highlighter.bestLine("둘째 질문", "첫 줄\n둘째 줄")).isEqualTo(1);

        assertThat(embedder.queries.get()).isEqualTo(2);
        assertThat(embedder.passages.get("첫 줄").get()).isEqualTo(1);
        assertThat(embedder.passages.get("둘째 줄").get()).isEqualTo(1);
    }

    @Test
    void 줄_내용이_바뀌면_새로_계산한다() {
        var embedder = new CountingEmbedder();
        var highlighter = new LineHighlighter(null, null, embedder);

        highlighter.bestLine("첫 질문", "첫 줄");
        highlighter.bestLine("첫 질문", "첫 줄 수정");

        assertThat(embedder.passages.get("첫 줄").get()).isEqualTo(1);
        assertThat(embedder.passages.get("첫 줄 수정").get()).isEqualTo(1);
    }

    @Test
    void 캐시가_가득_차면_가장_오래_조회하지_않은_줄을_비운다() {
        var embedder = new CountingEmbedder();
        var highlighter = new LineHighlighter(null, null, embedder);
        for (int i = 0; i < 1024; i++) {
            highlighter.bestLine("질문", "줄" + i);
        }

        highlighter.bestLine("질문", "줄0");
        highlighter.bestLine("질문", "줄1024");
        highlighter.bestLine("질문", "줄0");
        highlighter.bestLine("질문", "줄1");

        assertThat(embedder.passages.get("줄0").get()).isEqualTo(1);
        assertThat(embedder.passages.get("줄1").get()).isEqualTo(2);
    }

    @Test
    void 동시_조회에서도_캐시된_벡터와_형광펜_결과를_유지한다() throws Exception {
        var embedder = new CountingEmbedder();
        var highlighter = new LineHighlighter(null, null, embedder);
        highlighter.bestLine("첫 질문", "첫 줄\n둘째 줄");
        List<Callable<Integer>> calls = IntStream.range(0, 40)
                .mapToObj(i -> (Callable<Integer>) () -> highlighter.bestLine("첫 질문", "첫 줄\n둘째 줄"))
                .toList();

        try (var pool = Executors.newFixedThreadPool(10)) {
            for (var result : pool.invokeAll(calls)) {
                assertThat(result.get()).isZero();
            }
        }

        assertThat(embedder.queries.get()).isEqualTo(41);
        assertThat(embedder.passages.get("첫 줄").get()).isEqualTo(1);
        assertThat(embedder.passages.get("둘째 줄").get()).isEqualTo(1);
    }
}
