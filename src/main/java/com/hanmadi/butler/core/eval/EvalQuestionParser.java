package com.hanmadi.butler.core.eval;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.Split;

/**
 * eval_questions.md(시험)·dev_questions.md(검증)의 마크다운 표를 읽는다.
 * 표 형식: | 번호 | 질문 | 정답 문서(NN·없음·도구) | 유형 | ...
 */
@Component
public class EvalQuestionParser {

    private static final Pattern ROW =
            Pattern.compile("^\\|\\s*([DH]?\\d+)\\s*\\|\\s*(.+?)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(.+?)\\s*\\|");

    public List<EvalQuestion> parse(Path file, Split split) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("평가 문항 파일을 읽지 못했다: " + file.toAbsolutePath(), e);
        }
        return lines.stream()
                .map(ROW::matcher)
                .filter(Matcher::find)
                .map(m -> toQuestion(m, split))
                .toList();
    }

    private EvalQuestion toQuestion(Matcher m, Split split) {
        String no = m.group(1);
        String code = split == Split.TEST ? "Q" + no
                : split == Split.HOLDOUT && !no.startsWith("H") ? "H" + no : no;
        String text = m.group(2);
        String answer = m.group(3);
        String category = m.group(4);
        if (answer.matches("\\d{2}")) {
            return new EvalQuestion(code, split, text, category, ExpectedKind.DOC, answer, null);
        }
        return switch (answer) {
            case "없음" -> new EvalQuestion(code, split, text, category, ExpectedKind.NOT_FOUND, null, null);
            case "도구" -> new EvalQuestion(code, split, text, category, ExpectedKind.TOOL, null, null);
            default -> throw new IllegalArgumentException("알 수 없는 정답 표기: " + code + " → " + answer);
        };
    }
}
