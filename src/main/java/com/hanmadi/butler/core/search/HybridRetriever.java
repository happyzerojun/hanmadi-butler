package com.hanmadi.butler.core.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.eval.EvalEnums.SearchMode;

/**
 * BM25·벡터·하이브리드 검색. 하이브리드는 두 방식 상위 후보를 RRF(k=60)로 합친다.
 * RRF는 순위만 쓰므로 점수 척도가 다른 두 방식을 정규화 없이 합칠 수 있다(설계 5.4-4).
 * RRF 점수는 절대 기준이 아니므로 "찾지 못함" 판정에는 쓰지 않는다.
 */
@Component
public class HybridRetriever {

    public static final int RRF_K = 60;
    public static final int CANDIDATES = 20;

    private final Bm25Index bm25;
    private final VectorSearch vector;

    public HybridRetriever(Bm25Index bm25, VectorSearch vector) {
        this.bm25 = bm25;
        this.vector = vector;
    }

    public record Options(SearchMode mode, boolean useSynonyms) {
        public static Options defaults() {
            return new Options(SearchMode.HYBRID, true);
        }
    }

    /**
     * @param bm25Hits   BM25 상위 후보(하이브리드·BM25 모드)
     * @param vectorHits 벡터 상위 후보(하이브리드·벡터 모드). 1위의 score가 코사인 유사도다.
     * @param ranked     최종 순위
     */
    public record Retrieval(List<ScoredChunk> bm25Hits, List<ScoredChunk> vectorHits, List<ScoredChunk> ranked) {

        public double topCosine() {
            return vectorHits.isEmpty() ? 0.0 : vectorHits.get(0).score();
        }
    }

    public Retrieval retrieve(Long complexId, String query, int k, Options options) {
        List<ScoredChunk> b = options.mode() == SearchMode.VECTOR ? List.of()
                : bm25.search(query, CANDIDATES, options.useSynonyms());
        List<ScoredChunk> v = options.mode() == SearchMode.BM25 ? List.of()
                : vector.search(complexId, query, CANDIDATES);
        List<ScoredChunk> ranked = switch (options.mode()) {
            case BM25 -> b;
            case VECTOR -> v;
            case HYBRID -> rrf(b, v);
        };
        return new Retrieval(b, v, ranked.subList(0, Math.min(k, ranked.size())));
    }

    static List<ScoredChunk> rrf(List<ScoredChunk> a, List<ScoredChunk> b) {
        Map<Long, ScoredChunk> byId = new HashMap<>();
        Map<Long, Double> score = new HashMap<>();
        for (List<ScoredChunk> list : List.of(a, b)) {
            for (int i = 0; i < list.size(); i++) {
                ScoredChunk c = list.get(i);
                byId.putIfAbsent(c.chunkId(), c);
                score.merge(c.chunkId(), 1.0 / (RRF_K + i + 1), Double::sum);
            }
        }
        List<ScoredChunk> out = new ArrayList<>();
        for (var e : score.entrySet()) {
            ScoredChunk c = byId.get(e.getKey());
            out.add(new ScoredChunk(c.chunkId(), c.docId(), c.docNo(), c.docTitle(), c.section(), c.text(),
                    c.ordinal(), e.getValue()));
        }
        out.sort(Comparator.comparingDouble(ScoredChunk::score).reversed()
                .thenComparing(ScoredChunk::docNo)
                .thenComparingInt(ScoredChunk::ordinal));
        return out;
    }
}
