package com.hanmadi.butler.core.search;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.search.HybridRetriever.Retrieval;

/**
 * "찾지 못함" 판정(FR-02, 설계 5.4-5). 둘 다 통과해야 답한다.
 * (a) 벡터 1위 코사인 ≥ minCosine (벡터를 못 쓰면 이 조건은 건너뛴다)
 * (b) 질문 핵심어 포함률 ≥ minCoverage: 질문 명사에서 일반어를 빼고, 상위 청크(제목·섹션·본문)에
 *     그 단어나 동의어가 들어 있는 비율.
 * 측정해 보니 코사인만으로는 답 있는 질문(0.81~0.91)과 없는 질문(0.82~0.88)이 겹쳐 구분이 안 된다.
 * 기준값과 일반어 목록은 검증(DEV) 세트로만 조정한다.
 */
@Component
public class AnswerabilityGate {

    @ConfigurationProperties(prefix = "app.search.gate")
    public record Props(double minCosine, double minCoverage, int topChunks) {
        public Props {
            if (minCoverage <= 0) {
                minCoverage = 0.5;
            }
            if (topChunks <= 0) {
                topChunks = 3;
            }
        }
    }

    /** 판정 근거를 그대로 남겨 화면의 "AI가 한 일" 패널과 평가에 쓴다. */
    public record Verdict(boolean answerable, double topCosine, double coverage, List<String> coreTerms,
                          List<String> missingTerms, String reason) {
    }

    private final KoreanTextAnalyzer analyzer;
    private final SynonymDictionary synonyms;
    private final Props props;
    private final Set<String> generic;

    public AnswerabilityGate(KoreanTextAnalyzer analyzer, SynonymDictionary synonyms, Props props,
                             SeedProperties seed) {
        this.analyzer = analyzer;
        this.synonyms = synonyms;
        this.props = props;
        try {
            this.generic = Files.readAllLines(seed.genericTerms(), StandardCharsets.UTF_8).stream()
                    .map(String::strip)
                    .filter(l -> !l.isEmpty() && !l.startsWith("#"))
                    .collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException("일반어 목록을 읽지 못했다: " + seed.genericTerms(), e);
        }
    }

    public Props props() {
        return props;
    }

    public List<String> coreTerms(String query) {
        Set<String> out = new LinkedHashSet<>();
        for (String n : analyzer.nouns(query)) {
            if (!generic.contains(n)) {
                out.add(n);
            }
        }
        return new ArrayList<>(out);
    }

    public Verdict judge(String query, Retrieval retrieval) {
        List<ScoredChunk> top = retrieval.ranked().subList(0, Math.min(props.topChunks(), retrieval.ranked().size()));
        if (top.isEmpty()) {
            return new Verdict(false, 0, 0, coreTerms(query), coreTerms(query), "검색 결과 없음");
        }
        String haystack = top.stream()
                .map(c -> c.docTitle() + " " + (c.section() == null ? "" : c.section()) + " " + c.text())
                .collect(Collectors.joining("\n"))
                .toLowerCase();
        List<String> terms = coreTerms(query);
        List<String> missing = new ArrayList<>();
        for (String t : terms) {
            boolean found = haystack.contains(t) || synonyms.rawSynonyms(t).stream().anyMatch(haystack::contains);
            if (!found) {
                missing.add(t);
            }
        }
        double coverage = terms.isEmpty() ? 1.0 : (terms.size() - missing.size()) / (double) terms.size();
        boolean vectorUsed = !retrieval.vectorHits().isEmpty();
        double cos = retrieval.topCosine();

        if (vectorUsed && cos < props.minCosine()) {
            return new Verdict(false, cos, coverage, terms, missing,
                    String.format("의미 유사도 %.3f < 기준 %.3f", cos, props.minCosine()));
        }
        if (coverage < props.minCoverage()) {
            return new Verdict(false, cos, coverage, terms, missing,
                    String.format("핵심어 포함률 %.2f < 기준 %.2f, 문서에 없는 말: %s", coverage, props.minCoverage(),
                            missing));
        }
        return new Verdict(true, cos, coverage, terms, missing, "통과");
    }
}
