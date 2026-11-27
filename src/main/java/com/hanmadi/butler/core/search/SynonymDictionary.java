package com.hanmadi.butler.core.search;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;

/**
 * 질의 확장용 동의어(seed/search/synonyms.txt). 단어는 분석기 토큰으로 바꿔 비교하므로
 * "차"가 "주차" 안에 들어 있다고 확장되는 일은 없다.
 */
@Component
public class SynonymDictionary {

    private final List<Set<String>> groups = new ArrayList<>();
    private final List<Set<String>> rawGroups = new ArrayList<>();

    public SynonymDictionary(SeedProperties seed, KoreanTextAnalyzer analyzer) {
        List<String> lines;
        try {
            lines = Files.readAllLines(seed.synonyms(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("동의어 사전을 읽지 못했다: " + seed.synonyms(), e);
        }
        for (String line : lines) {
            String l = line.strip();
            if (l.isEmpty() || l.startsWith("#")) {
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

    /** 질의 토큰에 대한 확장 토큰(원래 토큰은 빼고). */
    public Set<String> expand(List<String> queryTokens) {
        Set<String> out = new LinkedHashSet<>();
        for (Set<String> g : groups) {
            if (queryTokens.stream().anyMatch(g::contains)) {
                out.addAll(g);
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

    public int groupCount() {
        return groups.size();
    }
}
