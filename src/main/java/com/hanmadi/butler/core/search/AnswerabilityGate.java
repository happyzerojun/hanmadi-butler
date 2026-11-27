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

    /**
     * scope: TOP_CHUNKS = 상위 문단에 핵심어가 있는가(E2, 초기안), CORPUS = 단지 문서 어디에라도 있는가(E7),
     * DOCUMENT = 단지 문서 하나 안에 핵심어가 함께 있는가(E7c, 포함률이 가장 높은 문서 기준),
     * TOP_DOCS = 상위 문단이 속한 문서 하나 안에 함께 있는가(E7d, DOCUMENT를 검색 상위 문서로 좁힘),
     * LINE = 단지 문서의 한 줄(문서 제목·섹션 포함) 안에 함께 있는가(E8).
     * subtokens: 복합어를 Nori로 쪼갠 2글자 이상 조각이 있어도 "있다"로 본다(E7).
     * minTermLength: 이 길이보다 짧은 핵심어는 뺀다(E9a, 2면 "장·문" 같은 한 글자 조각 제외).
     *     빼고 나서 핵심어가 하나도 남지 않으면 근거를 확인할 말이 없으므로 거절한다.
     */
    public enum Scope { TOP_CHUNKS, CORPUS, DOCUMENT, TOP_DOCS, LINE }

    /**
     * '가까운 오답'(시설·주제는 문서에 있는데 묻는 세부가 없음) 거절 규칙(E11). 여러 개를 함께 켤 수 있다.
     * UNKNOWN_TERM(E11a): 핵심어(동의어 포함) 중 단지 문서 어디에도 없는 말이 하나라도 있으면 거절.
     * RAREST_ON_LINE(E11b): 문서 빈도가 가장 낮은 핵심어가 기준 줄(핵심어가 가장 많이 함께 있는 줄)에 있어야 한다.
     */
    public enum NearMiss { UNKNOWN_TERM, RAREST_ON_LINE, ANSWER_FORM }

    /** E11d: 금액을 묻는 말. 기준 줄에 "3만 원" 같은 금액이 있어야 한다. */
    private static final java.util.regex.Pattern ASKS_PRICE =
            java.util.regex.Pattern.compile("얼마|가격|요금|이용료|대여비");
    private static final java.util.regex.Pattern PRICE =
            java.util.regex.Pattern.compile("\\d[\\d,]*\\s*(만|천)?\\s*원");
    /** E11d: "몇 장/몇 대/몇 명…"처럼 개수·단위를 묻는 말. 기준 줄에 그 단위가 붙은 숫자가 있어야 한다. */
    private static final java.util.regex.Pattern ASKS_COUNT = java.util.regex.Pattern.compile(
            "몇\\s*(시간|호기|퍼센트|데시벨|장|대|명|번|회|개|박|층|살|세|년|일|분|시)");

    @ConfigurationProperties(prefix = "app.search.gate")
    public record Props(double minCosine, double minCoverage, int topChunks, Scope scope, boolean subtokens,
                        int minTermLength, List<NearMiss> nearMiss) {
        public Props {
            if (nearMiss == null) {
                nearMiss = List.of();
            }
            if (minTermLength <= 0) {
                minTermLength = 1;
            }
            if (scope == null) {
                scope = Scope.TOP_CHUNKS;
            }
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
    private final CorpusText corpus;

    public AnswerabilityGate(KoreanTextAnalyzer analyzer, SynonymDictionary synonyms, Props props,
                             SeedProperties seed, CorpusText corpus) {
        this.corpus = corpus;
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
            if (!generic.contains(n) && n.length() >= props.minTermLength()) {
                out.add(n);
            }
        }
        return new ArrayList<>(out);
    }

    /** 그 말(또는 동의어, 설정에 따라 복합어 조각)이 텍스트에 있는가. */
    private boolean present(String term, java.util.function.Predicate<String> inText,
                            java.util.Map<String, Set<String>> ruleTargets) {
        if (inText.test(term) || synonyms.rawSynonyms(term).stream().anyMatch(inText)) {
            return true;
        }
        // E9c: 구어 → 문서 표현 규칙에 걸린 핵심어는 문서 표현이 있으면 "있다"
        if (ruleTargets.getOrDefault(term, Set.of()).stream().map(String::toLowerCase).anyMatch(inText)) {
            return true;
        }
        if (props.subtokens()) {
            for (String part : analyzer.tokens(term)) {
                if (part.length() >= 2 && !part.equals(term) && !generic.contains(part) && inText.test(part)) {
                    return true;
                }
            }
        }
        return false;
    }

    private List<String> missingIn(List<String> terms, java.util.function.Predicate<String> inText,
                                   java.util.Map<String, Set<String>> ruleTargets) {
        List<String> missing = new ArrayList<>();
        for (String t : terms) {
            if (!present(t, inText, ruleTargets)) {
                missing.add(t);
            }
        }
        return missing;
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
        var ruleTargets = synonyms.ruleTargets(query);
        if (terms.isEmpty() && props.minTermLength() > 1) {
            // E9a: 한 글자 조각만 있던 질문은 확인할 핵심어가 없다 → 추측하지 않고 거절
            return new Verdict(false, retrieval.topCosine(), 0, terms, terms, "확인할 핵심어 없음(한 글자 조각만 있음)");
        }
        List<String> missing;
        List<String> bestLines = new ArrayList<>();
        if (props.scope() == Scope.DOCUMENT || props.scope() == Scope.TOP_DOCS || props.scope() == Scope.LINE) {
            missing = new ArrayList<>(terms);
            java.util.Collection<String> docs = props.scope() == Scope.DOCUMENT ? corpus.documents()
                    : props.scope() == Scope.LINE ? corpus.lines()
                    : top.stream().map(ScoredChunk::docId).distinct().map(corpus::document).toList();
            for (String doc : docs) {
                List<String> m = missingIn(terms, doc::contains, ruleTargets);
                if (m.size() < missing.size()) {
                    missing = m;
                    bestLines.clear();
                }
                if (m.size() == missing.size() && m.size() < terms.size()) {
                    bestLines.add(doc);
                }
            }
        } else {
            missing = missingIn(terms, props.scope() == Scope.CORPUS ? corpus::contains : haystack::contains, ruleTargets);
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
                    String.format("핵심어 포함률 %.2f < 기준 %.2f, 단지 문서에 없는 말: %s", coverage, props.minCoverage(),
                            missing));
        }
        if (props.nearMiss().contains(NearMiss.UNKNOWN_TERM)) {
            List<String> unknown = missingIn(terms, corpus::contains, ruleTargets);
            if (!unknown.isEmpty()) {
                return new Verdict(false, cos, coverage, terms, missing,
                        "단지 문서 어디에도 없는 말: " + unknown + " (묻는 세부 정보가 문서에 없음)");
            }
        }
        if (props.nearMiss().contains(NearMiss.RAREST_ON_LINE) && props.scope() == Scope.LINE && !terms.isEmpty()) {
            // 문서 빈도(그 말이나 동의어가 나오는 단지 문서 수)가 가장 낮은 핵심어들
            java.util.Map<String, Long> df = new java.util.LinkedHashMap<>();
            for (String t : terms) {
                df.put(t, corpus.documents().stream()
                        .filter(d -> present(t, d::contains, ruleTargets)).count());
            }
            long min = java.util.Collections.min(df.values());
            List<String> rarest = df.entrySet().stream().filter(e -> e.getValue() == min).map(java.util.Map.Entry::getKey)
                    .toList();
            boolean onLine = min > 0 && bestLines.stream()
                    .anyMatch(l -> rarest.stream().anyMatch(t -> present(t, l::contains, ruleTargets)));
            if (!onLine) {
                return new Verdict(false, cos, coverage, terms, missing,
                        "가장 드문 핵심어 " + rarest + "가 기준 줄에 없음 (묻는 세부 정보가 문서에 없음)");
            }
        }
        if (props.nearMiss().contains(NearMiss.ANSWER_FORM) && props.scope() == Scope.LINE) {
            String form = askedForm(query);
            if (form != null && bestLines.stream().noneMatch(l -> hasForm(l, form))) {
                return new Verdict(false, cos, coverage, terms, missing,
                        "질문이 묻는 " + ("price".equals(form) ? "금액" : "'" + form + "' 단위 값") + "이 기준 줄에 없음"
                                + " (묻는 세부 정보가 문서에 없음)");
            }
        }
        return new Verdict(true, cos, coverage, terms, missing, "통과");
    }

    /**
     * 텍스트에 질문 핵심어(한 글자 제외, 동의어·구어 규칙 포함)가 하나라도 있는가. "찾지 못함" 아래 관련 문서 링크를
     * 거를 때 쓴다(결정 1 보완): 핵심어가 하나도 없는 문단은 관련 문서로 보여 주지 않는다.
     */
    public boolean mentionsAnyCoreTerm(String query, String text) {
        String hay = text.toLowerCase();
        var ruleTargets = synonyms.ruleTargets(query);
        return coreTerms(query).stream().filter(t -> t.length() >= 2)
                .anyMatch(t -> present(t, hay::contains, ruleTargets));
    }

    /** 질문이 묻는 답의 형식: "price"(금액), 개수 단위(예: "장", "명"), 없으면 null. */
    static String askedForm(String query) {
        var c = ASKS_COUNT.matcher(query);
        if (c.find()) {
            return c.group(1);
        }
        return ASKS_PRICE.matcher(query).find() ? "price" : null;
    }

    static boolean hasForm(String line, String form) {
        if ("price".equals(form)) {
            return PRICE.matcher(line).find();
        }
        String units = switch (form) {
            case "번", "회" -> "번|회";
            case "살", "세" -> "살|세";
            case "퍼센트" -> "퍼센트|%";
            default -> java.util.regex.Pattern.quote(form);
        };
        return java.util.regex.Pattern.compile("\\d\\s*(" + units + ")").matcher(line).find();
    }
}
