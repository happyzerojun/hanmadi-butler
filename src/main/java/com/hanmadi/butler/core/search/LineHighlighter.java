package com.hanmadi.butler.core.search;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * 근거 청크에서 형광펜을 칠할 줄을 고른다(결정 Q1). LLM을 쓰지 않으므로 항상 같은 줄이 나온다.
 * 기본: 질문과 의미가 가장 가까운 줄(임베딩 코사인).
 * 모델이 없을 때: 질문 토큰(동의어 포함)이 가장 많이 겹치는 줄, 같으면 앞줄.
 * 실험 기록(docs/eval/experiments.md E3): "토큰 겹침 우선 + 코사인 동점 처리"보다 코사인만 쓰는 쪽이
 * 시험 세트 형광펜 정답 13/15 vs 12/15로 같거나 나았고, 검증 세트는 7/9로 같았다.
 * LLM 키가 생기면 답변 생성 시 근거 줄을 LLM이 고르고 코드가 존재 여부만 확인하는 방식으로 바꿀 수 있다.
 */
@Component
public class LineHighlighter {

    private final KoreanTextAnalyzer analyzer;
    private final SynonymDictionary synonyms;
    private final E5Embedder embedder;

    public LineHighlighter(KoreanTextAnalyzer analyzer, SynonymDictionary synonyms, E5Embedder embedder) {
        this.analyzer = analyzer;
        this.synonyms = synonyms;
        this.embedder = embedder;
    }

    /** @return 형광펜 줄 번호(0부터). 고를 근거가 없으면 -1 */
    public int bestLine(String query, String chunkText) {
        List<String> lines = chunkText.lines().toList();
        if (lines.isEmpty()) {
            return -1;
        }
        return embedder.available() ? byCosine(query, lines) : byOverlap(query, lines);
    }

    private int byCosine(String query, List<String> lines) {
        float[] q = embedder.embedQuery(query);
        int best = -1;
        double bestCos = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            float[] v = embedder.embedPassages(List.of(lines.get(i)))[0];
            double cos = 0;
            for (int d = 0; d < v.length; d++) {
                cos += q[d] * v[d];
            }
            if (cos > bestCos) {
                bestCos = cos;
                best = i;
            }
        }
        return best;
    }

    private int byOverlap(String query, List<String> lines) {
        List<String> qTokens = analyzer.tokens(query);
        Set<String> terms = new LinkedHashSet<>(qTokens);
        terms.addAll(synonyms.expand(qTokens));
        int best = -1;
        int bestScore = 0;
        for (int i = 0; i < lines.size(); i++) {
            Set<String> lineTokens = new HashSet<>(analyzer.tokens(lines.get(i)));
            int score = (int) terms.stream().filter(lineTokens::contains).count();
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }
}
