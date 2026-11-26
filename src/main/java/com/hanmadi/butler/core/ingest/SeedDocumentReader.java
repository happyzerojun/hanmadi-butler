package com.hanmadi.butler.core.ingest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

/**
 * seed/docs/NN_이름.md 파일을 읽는다(DocumentSource 어댑터의 시드 구현).
 * 본문은 바꾸지 않고 그대로 읽는다. 줄바꿈만 LF로 통일한다.
 */
@Component
public class SeedDocumentReader {

    private static final Pattern FILE = Pattern.compile("^(\\d{2})_(.+)\\.md$");

    public record SeedDocument(String docNo, String title, DocType docType, String body, String sourcePath) {
    }

    public List<SeedDocument> readAll(Path docsDir) {
        try (Stream<Path> files = Files.list(docsDir)) {
            return files.filter(p -> FILE.matcher(p.getFileName().toString()).matches())
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .map(this::read)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("시드 문서 폴더를 읽지 못했다: " + docsDir.toAbsolutePath(), e);
        }
    }

    public SeedDocument read(Path file) {
        String name = file.getFileName().toString();
        Matcher m = FILE.matcher(name);
        if (!m.matches()) {
            throw new IllegalArgumentException("시드 문서 파일명은 NN_이름.md 형식이어야 한다: " + name);
        }
        String body;
        try {
            body = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String title = body.lines()
                .filter(l -> l.startsWith("# "))
                .findFirst()
                .map(l -> l.substring(2).trim())
                .orElse(m.group(2).replace('_', ' '));
        return new SeedDocument(m.group(1), title, classify(name, title), body, "seed/docs/" + name);
    }

    /** 파일명·제목으로 분류: 공지 → NOTICE, 관리규약·별표 → RULE, 그 외 안내 → GUIDE. */
    static DocType classify(String fileName, String title) {
        if (fileName.contains("_공지_") || title.startsWith("[공지]")) {
            return DocType.NOTICE;
        }
        if (title.contains("관리규약") || title.startsWith("별표")) {
            return DocType.RULE;
        }
        return DocType.GUIDE;
    }
}
