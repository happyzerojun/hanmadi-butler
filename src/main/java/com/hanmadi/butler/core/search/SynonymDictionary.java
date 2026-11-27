package com.hanmadi.butler.core.search;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;

/**
 * 질의 확장용 동의어(seed/search/synonyms.txt). 단어는 분석기 토큰으로 바꿔 비교하므로
 * "차"가 "주차" 안에 들어 있다고 확장되는 일은 없다.
 * E9c: synonyms_colloquial.txt의 한 방향 규칙("음쓰 => 음식물 쓰레기")도 읽는다. 왼쪽 말의 토큰이 질문 토큰에
 * 모두 있으면 오른쪽 말의 토큰을 더한다. 반대 방향으로는 넓히지 않는다.
 */
@Component
public class SynonymDictionary {

    /** 한 방향 규칙: 왼쪽(구어) 한 항목의 토큰 집합 → 오른쪽(문서 표현) 원문들과 그 토큰. */
    private record Rule(String source, Set<String> sourceTokens, List<String> targets, Set<String> targetTokens) {
    }

    private final List<Set<String>> groups = new ArrayList<>();
    private final List<Set<String>> rawGroups = new ArrayList<>();
    private final List<Rule> rules = new ArrayList<>();
    private final KoreanTextAnalyzer analyzer;

    public SynonymDictionary(SeedProperties seed, KoreanTextAnalyzer analyzer, ColloquialProps colloquial) {
        this.analyzer = analyzer;
        List<String> lines;
        try {
            lines = new ArrayList<>(Files.readAllLines(seed.synonyms(), StandardCharsets.UTF_8));
            if (colloquial != null && colloquial.synonyms()) {
                lines.addAll(Files.readAllLines(seed.colloquialSynonyms(), StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("동의어 사전을 읽지 못했다: " + seed.synonyms(), e);
        }
        for (String line : lines) {
            String l = line.strip();
            if (l.isEmpty() || l.startsWith("#")) {
                continue;
            }
            if (l.contains("=>")) {
                parseRule(l);
                continue;
            }
            Set<String> group = new LinkedHashSet<>();
            Set<String> raw = new LinkedHashSet<>();
            for (String word : l.split(",")) {
                raw.add(word.strip());
                List<String> t = analyzer.tokens(word.strip());
                if (!t.isEmpty()) {
                    group.add(t.get(0));
                }
            }
            if (group.size() > 1) {
                groups.add(group);
            }
            if (raw.size() > 1) {
                rawGroups.add(raw);
            }
        }
    }

    private void parseRule(String line) {
        String[] sides = line.split("=>", 2);
        List<String> targets = new ArrayList<>();
        Set<String> targetTokens = new LinkedHashSet<>();
        for (String t : sides[1].split(",")) {
            String w = t.strip();
            if (!w.isEmpty()) {
                targets.add(w);
                targetTokens.addAll(analyzer.tokens(w));
            }
        }
        for (String s : sides[0].split(",")) {
            String w = s.strip();
            Set<String> tokens = new LinkedHashSet<>(analyzer.tokens(w));
            if (!w.isEmpty() && !tokens.isEmpty() && !targets.isEmpty()) {
                rules.add(new Rule(w, tokens, List.copyOf(targets), targetTokens));
            }
        }
    }

    /** 질의 토큰에 대한 확장 토큰(원래 토큰은 빼고). */
    public Set<String> expand(List<String> queryTokens) {
        Set<String> out = new LinkedHashSet<>();
        for (Set<String> g : groups) {
            if (queryTokens.stream().anyMatch(g::contains)) {
                out.addAll(g);
            }
        }
        for (Rule r : rules) {
            if (queryTokens.containsAll(r.sourceTokens())) {
                out.addAll(r.targetTokens());
            }
        }
        out.removeAll(queryTokens);
        return out;
    }

    /** 원래 단어 기준 동의어(형광펜·핵심어 포함 검사용). 같은 줄의 다른 단어들을 돌려준다. */
    public Set<String> rawSynonyms(String word) {
        Set<String> out = new LinkedHashSet<>();
        for (Set<String> g : rawGroups) {
            if (g.contains(word)) {
                out.addAll(g);
            }
        }
        out.remove(word);
        return out;
    }

    /**
     * 질문에 걸린 한 방향 규칙을 핵심어별로 돌려준다(근거 판정용). 키는 규칙 왼쪽 말과 그 토큰·어절,
     * 값은 오른쪽 문서 표현 원문. 예: "음쓰 버려도 돼?" → {음쓰: [음식물 쓰레기]}.
     */
    public Map<String, Set<String>> ruleTargets(String query) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        if (rules.isEmpty()) {
            return out;
        }
        Set<String> qTokens = new LinkedHashSet<>(analyzer.tokens(query));
        for (Rule r : rules) {
            if (!qTokens.containsAll(r.sourceTokens())) {
                continue;
            }
            Set<String> keys = new LinkedHashSet<>(r.sourceTokens());
            keys.add(r.source().toLowerCase());
            for (String w : r.source().split("\\s+")) {
                keys.add(w.toLowerCase());
            }
            for (String k : keys) {
                out.computeIfAbsent(k, x -> new LinkedHashSet<>()).addAll(r.targets());
            }
        }
        return out;
    }

    public int groupCount() {
        return groups.size();
    }

    public int ruleCount() {
        return rules.size();
    }
}
