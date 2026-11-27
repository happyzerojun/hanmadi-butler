package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** 시드 원본 정합성: 문서 10개, CSV 12행, 평가 문항의 정답 문서 번호가 실제 파일로 존재. */
class SeedIntegrityTest {

    static final Path SEED = Path.of("seed");
    static final Pattern ROW = Pattern.compile("^\\|\\s*(D?\\d+)\\s*\\|\\s*(.+?)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(.+?)\\s*\\|");

    @Test
    void 문서는_01부터_10까지_10개다() throws IOException {
        assertThat(docNos()).containsExactlyInAnyOrder("01", "02", "03", "04", "05", "06", "07", "08", "09", "10");
    }

    @Test
    void 에너지_CSV는_2025_12부터_2026_11까지_12행이다() throws IOException {
        List<String> lines = Files.readAllLines(SEED.resolve("energy/energy_household_101-1203.csv"), StandardCharsets.UTF_8);
        assertThat(lines.get(0)).isEqualTo(
                "month,electricity_kwh,gas_m3,water_m3,peer_electricity_kwh,peer_gas_m3,peer_water_m3");
        List<String> rows = lines.subList(1, lines.size()).stream().filter(l -> !l.isBlank()).toList();
        assertThat(rows).hasSize(12);
        assertThat(rows.get(0)).startsWith("2025-12,");
        assertThat(rows.get(11)).startsWith("2026-11,340,");
    }

    @Test
    void 시험_세트_20문항의_정답_문서가_존재한다() throws IOException {
        assertAnswersExist("eval/eval_questions.md", 20);
    }

    @Test
    void 검증_세트_22문항의_정답_문서가_존재한다() throws IOException {
        assertAnswersExist("eval/dev_questions.md", 22);
    }

    @Test
    void 이차_검증_세트_20문항의_정답_문서가_존재하고_DEV와_번호가_겹치지_않는다() throws IOException {
        assertAnswersExist("eval/dev2_questions.md", 20);
        String dev = Files.readString(SEED.resolve("eval/dev_questions.md"), StandardCharsets.UTF_8);
        for (String line : Files.readAllLines(SEED.resolve("eval/dev2_questions.md"), StandardCharsets.UTF_8)) {
            Matcher m = ROW.matcher(line);
            if (m.find()) {
                assertThat(dev).as("DEV2 문항 번호 %s가 DEV에 있다", m.group(1)).doesNotContain("| " + m.group(1) + " |");
            }
        }
    }

    @Test
    void 삼차_검증_세트_20문항의_정답_문서가_존재하고_근거_없음과_답_있음이_반반이다() throws IOException {
        assertAnswersExist("eval/dev3_questions.md", 20);
        long notFound = Files.readAllLines(SEED.resolve("eval/dev3_questions.md"), StandardCharsets.UTF_8).stream()
                .map(ROW::matcher).filter(Matcher::find).filter(m -> m.group(3).equals("없음")).count();
        assertThat(notFound).isEqualTo(10);
    }

    private void assertAnswersExist(String file, int expectedCount) throws IOException {
        Set<String> docNos = docNos();
        List<String[]> rows = Files.readAllLines(SEED.resolve(file), StandardCharsets.UTF_8).stream()
                .map(ROW::matcher)
                .filter(Matcher::find)
                .map(m -> new String[] {m.group(1), m.group(3)})
                .toList();
        assertThat(rows).hasSize(expectedCount);
        for (String[] r : rows) {
            String answer = r[1];
            if (answer.matches("\\d{2}")) {
                assertThat(docNos).as("문항 %s의 정답 문서", r[0]).contains(answer);
            } else {
                assertThat(answer).as("문항 %s의 정답 표기", r[0]).isIn("없음", "도구");
            }
        }
    }

    private Set<String> docNos() throws IOException {
        try (Stream<Path> files = Files.list(SEED.resolve("docs"))) {
            return files.map(p -> p.getFileName().toString().substring(0, 2)).collect(Collectors.toSet());
        }
    }
}
