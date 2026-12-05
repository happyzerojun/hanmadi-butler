package com.hanmadi.butler.core.search;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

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

    private static final int MAX_CACHED_LINES = 1024;

    /** "언제·며칠·몇 시" 질문이면 날짜·시각이 든 줄만 후보로 삼는다(질문 유형 → 답 유형). */
    static final Pattern WHEN_QUESTION = Pattern.compile(
            "(언제|며칠|몇\\s*시(?!간)|날짜|일정|기간|다음\\s*주|이번\\s*주|다음\\s*달|이번\\s*달|오늘|내일)");
    /** 1순위: 날짜가 든 줄, 2순위: 시각만 든 줄. */
    static final Pattern DATE_LINE = Pattern.compile("(\\d+\\s*월\\s*\\d+\\s*일|\\d+\\s*월|요일)");
    static final Pattern TIME_LINE = Pattern.compile("(\\d+\\s*시|오전|오후)");
    /** 공지 끝의 게시일·서명 줄("2026년 11월 24일 한울마을 관리사무소")은 답이 아니다. */
    static final Pattern SIGNATURE = Pattern.compile("^\\s*\\d{4}년.*관리사무소\\s*$");

    private final KoreanTextAnalyzer analyzer;
    private final SynonymDictionary synonyms;
    private final E5Embedder embedder;
    private final Map<String, float[]> lineEmbeddings = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, float[]> eldest) {
                    return size() > MAX_CACHED_LINES;
                }
            });

    public LineHighlighter(KoreanTextAnalyzer analyzer, SynonymDictionary synonyms, E5Embedder embedder) {
        this.analyzer = analyzer;
        this.synonyms = synonyms;
        this.embedder = embedder;
    }

    /** @return 형광펜 줄 번호(0부터). 고를 근거가 없으면 -1 */
    public int bestLine(String query, String chunkText) {
        return bestLine(query, chunkText, null);
    }

    /** @param queryVector 같은 질문으로 이미 계산한 임베딩. 없으면(null) 여기서 계산한다. */
    public int bestLine(String query, String chunkText, float[] queryVector) {
        List<String> lines = chunkText.lines().toList();
        if (lines.isEmpty()) {
            return -1;
        }
        List<Integer> all = new java.util.ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).isBlank() && !SIGNATURE.matcher(lines.get(i)).matches()) {
                all.add(i);
            }
        }
        if (all.isEmpty()) {
            return -1;
        }
        List<Integer> candidates = all;
        if (WHEN_QUESTION.matcher(query).find()) {
            List<Integer> dates = all.stream().filter(i -> DATE_LINE.matcher(lines.get(i)).find()).toList();
            List<Integer> times = all.stream().filter(i -> TIME_LINE.matcher(lines.get(i)).find()).toList();
            candidates = !dates.isEmpty() ? dates : !times.isEmpty() ? times : all;
        }
        if (!embedder.available()) {
            return byOverlap(query, lines, candidates);
        }
        return byCosine(queryVector != null ? queryVector : embedder.embedQuery(query), lines, candidates);
    }

    private int byCosine(float[] q, List<String> lines, List<Integer> candidates) {
        int best = -1;
        double bestCos = Double.NEGATIVE_INFINITY;
        for (int i : candidates) {
            String line = lines.get(i);
            float[] v = lineEmbeddings.get(line);
            if (v == null) {
                // 추론 중에는 캐시 락을 잡지 않아 다른 줄의 캐시 조회를 막지 않는다.
                v = embedder.embedPassages(List.of(line))[0];
                lineEmbeddings.putIfAbsent(line, v);
            }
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

    private int byOverlap(String query, List<String> lines, List<Integer> candidates) {
        List<String> qTokens = analyzer.tokens(query);
        Set<String> terms = new LinkedHashSet<>(qTokens);
        terms.addAll(synonyms.expand(qTokens));
        int best = -1;
        int bestScore = 0;
        for (int i : candidates) {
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
