package com.hanmadi.butler.core.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** 실제 ONNX 모델로 동시 추론을 검사한다. 모델이 없으면 건너뛴다. */
class E5EmbedderConcurrencyTest {

    static final E5Embedder embedder = new E5Embedder(new EmbeddingProperties(true, null, null, 0));

    @BeforeAll
    static void loadModel() {
        assumeTrue(embedder.available(), "임베딩 모델 없음: ./gradlew downloadModel");
        embedder.embedQuery("워밍업");
    }

    @AfterAll
    static void close() throws Exception {
        embedder.close();
    }

    @Test
    void 추론은_객체_모니터를_기다리지_않는다() throws Exception {
        synchronized (embedder) {
            // 추론이 synchronized(this)면 여기서 끝나지 않는다.
            float[] v = CompletableFuture.supplyAsync(() -> embedder.embedQuery("분리수거 요일"))
                    .get(5, TimeUnit.SECONDS);
            assertThat(v).hasSize(E5Embedder.DIM);
        }
    }

    @Test
    void 동시에_계산해도_순차_결과와_같다() throws Exception {
        List<String> texts = List.of("주차장 도장 공사 언제야?", "비닐은 무슨 요일에 버려?",
                "층간소음은 어디에 말해?", "독서실 하루 최대 몇 시간?", "엘리베이터 점검 일정");
        List<float[]> expected = texts.stream().map(embedder::embedQuery).toList();

        try (var pool = Executors.newFixedThreadPool(10)) {
            List<Future<float[]>> results = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                String text = texts.get(i % texts.size());
                results.add(pool.submit(() -> embedder.embedQuery(text)));
            }
            for (int i = 0; i < results.size(); i++) {
                assertThat(results.get(i).get()).containsExactly(expected.get(i % texts.size()));
            }
        }
    }
}
