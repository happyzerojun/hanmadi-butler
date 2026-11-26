package com.hanmadi.butler.core.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 문서를 출처 표시 단위로 자른다(설계 5.4-1).
 * - "## 섹션" 단위로 자른다. 섹션 안에 "제n조" 줄이 있으면 조문마다 한 번 더 자른다(관리규약).
 * - 섹션이 없는 짧은 공지는 문서 전체가 청크 1개다.
 * - 제목 줄(# )과 "※" 안내 줄은 청크 본문에서 뺀다(검색 잡음).
 */
@Component
public class MarkdownChunker {

    private static final Pattern ARTICLE = Pattern.compile("^제\\d+조.*");
    private static final Pattern ARTICLE_LABEL = Pattern.compile("^(제\\d+조(?:\\([^)]*\\))?).*");

    public record Chunk(int ordinal, String section, String text) {
    }

    public List<Chunk> chunk(String body) {
        List<Section> sections = splitSections(body);
        List<Chunk> chunks = new ArrayList<>();
        for (Section s : sections) {
            if (s.lines.stream().anyMatch(l -> ARTICLE.matcher(l).matches())) {
                for (List<String> article : splitArticles(s.lines)) {
                    String label = articleLabel(article.get(0));
                    String section = s.heading == null ? label : s.heading + " · " + label;
                    add(chunks, section, article);
                }
            } else {
                add(chunks, s.heading, s.lines);
            }
        }
        return chunks;
    }

    private void add(List<Chunk> chunks, String section, List<String> lines) {
        String text = String.join("\n", lines).strip();
        if (!text.isEmpty()) {
            chunks.add(new Chunk(chunks.size(), section, text));
        }
    }

    private record Section(String heading, List<String> lines) {
    }

    private List<Section> splitSections(String body) {
        List<Section> sections = new ArrayList<>();
        Section current = new Section(null, new ArrayList<>());
        for (String raw : body.replace("\r\n", "\n").split("\n")) {
            String line = raw.stripTrailing();
            if (line.startsWith("# ") || line.startsWith("※")) {
                continue;
            }
            if (line.startsWith("## ")) {
                if (!current.lines.isEmpty() || current.heading != null) {
                    sections.add(current);
                }
                current = new Section(line.substring(3).trim(), new ArrayList<>());
                continue;
            }
            if (line.isBlank() && current.lines.isEmpty()) {
                continue;
            }
            current.lines.add(line);
        }
        if (!current.lines.isEmpty()) {
            sections.add(current);
        }
        return sections;
    }

    private List<List<String>> splitArticles(List<String> lines) {
        List<List<String>> articles = new ArrayList<>();
        List<String> current = null;
        for (String line : lines) {
            if (ARTICLE.matcher(line).matches()) {
                current = new ArrayList<>();
                articles.add(current);
            }
            if (current != null && !line.isBlank()) {
                current.add(line);
            }
        }
        return articles;
    }

    private String articleLabel(String firstLine) {
        var m = ARTICLE_LABEL.matcher(firstLine);
        return m.matches() ? m.group(1) : firstLine;
    }
}
