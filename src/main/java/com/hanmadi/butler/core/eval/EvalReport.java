package com.hanmadi.butler.core.eval;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import com.hanmadi.butler.core.eval.EvalEnums.SearchMode;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.eval.EvalRunner.Row;
import com.hanmadi.butler.core.eval.EvalRunner.Summary;

/** 평가 결과를 발표에 바로 붙일 수 있는 마크다운 표와 CSV로 쓴다(FR-10). */
public final class EvalReport {

    private EvalReport() {
    }

    public static String markdown(List<Summary> summaries, LocalDateTime at, String gitCommit, String gateProps) {
        StringBuilder md = new StringBuilder();
        md.append("# 한마디집사 평가 결과\n\n");
        md.append("- 실행: ").append(at).append(" (데모 기준 시각), 커밋 ").append(gitCommit == null ? "-" : gitCommit)
                .append('\n');
        md.append("- 세트: 시험(TEST, eval_questions.md 20문항)은 측정만, 검증(DEV, dev_questions.md 22문항)으로만 조정, ")
                .append("3차 검증(DEV3, dev3_questions.md)은 '가까운 오답' 근거 없음 조정용, ")
                .append("2차 검증(DEV2, dev2_questions.md)은 조정에 쓰지 않음(E11 이후에는 실패 유형을 본 뒤라 깨끗한 일반화 세트가 아님)\n");
        md.append("- 답변: LLM 모드에 따름(키·녹화본이 없으면 템플릿). 임베딩: multilingual-e5-small int8. 게이트: ").append(gateProps).append('\n');
        md.append("- 모든 단지·문서·수치는 가상 데이터\n\n");

        for (Split split : Split.values()) {
            List<Summary> ss = summaries.stream().filter(s -> s.config().split() == split).toList();
            if (ss.isEmpty()) {
                continue;
            }
            md.append("## ").append(split == Split.TEST ? "시험 세트(TEST)"
                    : split == Split.DEV ? "검증 세트(DEV)"
                    : split == Split.DEV3 ? "3차 검증 세트(DEV3, '가까운 오답' 근거 없음 조정용)"
                    : split == Split.DEV2 ? "2차 검증 세트(DEV2, 조정에 쓰지 않음. E11 이후 재측정은 실패 유형을 본 뒤라 깨끗한 일반화 수치가 아님)"
                    : "블라인드 세트(HOLDOUT, 사람이 작성·AI 미열람)").append("\n\n");
            md.append("### 검색 방식 비교\n\n");
            md.append("| 방식 | 동의어 | hit@1 | hit@3 | hit@5 | MRR | 근거 없음 정확도 | 답할지 말지 정확도 | 답했고 1위가 정답 |\n");
            md.append("|---|---|---|---|---|---|---|---|---|\n");
            for (Summary s : ss) {
                md.append("| ").append(modeKo(s.config().mode())).append(" | ")
                        .append(s.config().mode() == SearchMode.VECTOR ? "-" : s.config().synonyms() ? "켬" : "끔")
                        .append(" | ").append(frac(s.hit1(), s.docN())).append(" | ").append(frac(s.hit3(), s.docN()))
                        .append(" | ").append(frac(s.hit5(), s.docN())).append(" | ")
                        .append(String.format("%.3f", s.mrr())).append(" | ")
                        .append(frac(s.notFoundCorrect(), s.notFoundN())).append(" | ")
                        .append(frac(s.answerabilityCorrect(), s.answerabilityN())).append(" | ")
                        .append(frac(s.answeredTop1(), s.answeredDocN())).append(" |\n");
            }
            Summary main = ss.stream().filter(s -> s.config().mode() == SearchMode.HYBRID && s.config().synonyms())
                    .findFirst().orElse(ss.get(ss.size() - 1));
            md.append("\n### 끝까지 실행(하이브리드, 동의어 켬)\n\n");
            md.append("| 지표 | 값 |\n|---|---|\n");
            md.append("| 라우팅 정확도 | ").append(frac(main.routeCorrect(), main.routeN())).append(" |\n");
            md.append("| 인용률(답한 문서 문항 중 출처 문단 포함) | ").append(frac(main.citedOfAnswered(), main.answeredDocN()))
                    .append(" |\n");
            md.append("| 근거 없음 정확도 | ").append(frac(main.notFoundCorrect(), main.notFoundN())).append(" |\n");
            md.append("| 답했고 1위가 정답(답한 문서 문항 중 검색 1위 문서 = 정답) | ")
                    .append(frac(main.answeredTop1(), main.answeredDocN())).append(" |\n");
            md.append("| 도구와 다른 숫자를 말한 횟수 | **").append(main.numberMismatches()).append("** (목표 0) |\n");
            md.append("| 응답 시간 p50 / p95 | ").append(main.p50Ms()).append("ms / ").append(main.p95Ms())
                    .append("ms |\n");
            md.append("| LLM 문장 답변 수 | ").append(main.llmAnswers()).append("/").append(main.routeN())
                    .append(" (나머지는 템플릿) |\n");
            md.append("| 모델 초안 중 사실 검사가 막은 수 | ").append(main.guardCaught()).append("/").append(main.llmDrafts())
                    .append(" (막힌 초안은 템플릿으로 바꿔 화면에 나가지 않음) |\n");
            md.append("| 토큰(입력/출력) 합계 | ").append(main.inputTokens()).append(" / ").append(main.outputTokens())
                    .append(" |\n");
            md.append("| 추정 비용 | 합계 $").append(String.format("%.4f", main.costUsd())).append(", 문항당 $")
                    .append(String.format("%.4f", main.routeN() == 0 ? 0 : main.costUsd() / main.routeN()))
                    .append(" |\n\n");
            if (split == Split.HOLDOUT) {
                // 블라인드 문항은 문항별 표를 요약에 넣지 않는다(holdout-detail.md에 따로 저장, 개발 중 열람 금지).
                md.append("문항별 결과는 holdout-detail.md에 따로 저장했다(개발 중 열람하지 않음).\n\n");
                continue;
            }
            md.append("### 문항별(하이브리드, 동의어 켬)\n\n");
            md.append("| # | 질문 | 정답 | 상위 문서 | 순위 | 답함 | 라우팅 | 인용 | 숫자 | 답변 | ms | 토큰 |\n|---|---|---|---|---|---|---|---|---|---|---|---|\n");
            for (Row r : main.rows()) {
                md.append("| ").append(r.code()).append(" | ").append(r.question()).append(" | ").append(r.expected())
                        .append(" | ").append(String.join(", ", r.topDocs())).append(" | ")
                        .append(r.rank() == null ? "-" : r.rank()).append(" | ")
                        .append("도구".equals(r.expected()) ? "- (도구 답변)"
                                : r.correctAnswerability() ? (r.answered() ? "O 답함" : "O 못찾음")
                                : (r.answered() ? "X 답함" : "X 못찾음"))
                        .append(" | ").append(r.routeOk() ? "O " : "X ").append(r.route()).append(" | ")
                        .append(r.cited() ? "O" : "-").append(" | ").append(r.numberMismatch() ? "X" : "O")
                        .append(" | ").append(r.answerSource()).append(" | ").append(r.latencyMs()).append(" | ")
                        .append(r.inputTokens() + r.outputTokens()).append(" |\n");
            }
            md.append('\n');
        }
        md.append("주의: 근거 없음 문항은 세트당 3~6개뿐인 작은 표본이다(추정 수치로 다룬다). ")
                .append("'답할지 말지 정확도'는 게이트 판정만 본다. 게이트를 통과해도 엉뚱한 근거를 댈 수 있어 ")
                .append("'답했고 1위가 정답'을 함께 본다.\n");
        return md.toString();
    }

    public static String csv(List<Summary> summaries) {
        StringBuilder csv = new StringBuilder(
                "split,mode,synonyms,code,question,expected,top_docs,rank,answered,answerability_ok,route,route_ok,cited,number_mismatch,latency_ms,answer_source,input_tokens,output_tokens,cost_usd\n");
        for (Summary s : summaries) {
            if (s.config().split() == Split.HOLDOUT) {
                continue;
            }
            for (Row r : s.rows()) {
                csv.append(s.config().split()).append(',').append(s.config().mode()).append(',')
                        .append(s.config().synonyms()).append(',').append(r.code()).append(",\"")
                        .append(r.question().replace("\"", "\"\"")).append("\",").append(r.expected()).append(",\"")
                        .append(String.join(" ", r.topDocs())).append("\",").append(r.rank() == null ? "" : r.rank())
                        .append(',').append(r.answered()).append(',').append(r.correctAnswerability()).append(',')
                        .append(r.route()).append(',').append(r.routeOk()).append(',').append(r.cited()).append(',')
                        .append(r.numberMismatch()).append(',').append(r.latencyMs()).append(',')
                        .append(r.answerSource()).append(',').append(r.inputTokens()).append(',')
                        .append(r.outputTokens()).append(',').append(String.format("%.6f", r.costUsd())).append('\n');
            }
        }
        return csv.toString();
    }

    /** 블라인드 세트 문항별 결과(사람이 확인하는 용도). 개발 중 AI는 이 파일을 열지 않는다. */
    public static String holdoutDetail(List<Summary> summaries) {
        StringBuilder md = new StringBuilder("# 블라인드 세트 문항별 결과(하이브리드, 동의어 켬)\n\n");
        md.append("| # | 질문 | 정답 | 상위 문서 | 순위 | 답할지 말지 |\n|---|---|---|---|---|---|\n");
        summaries.stream().filter(s -> s.config().split() == Split.HOLDOUT && s.config().mode() == SearchMode.HYBRID
                        && s.config().synonyms())
                .flatMap(s -> s.rows().stream())
                .forEach(r -> md.append("| ").append(r.code()).append(" | ").append(r.question()).append(" | ")
                        .append(r.expected()).append(" | ").append(String.join(", ", r.topDocs())).append(" | ")
                        .append(r.rank() == null ? "-" : r.rank()).append(" | ")
                        .append(r.correctAnswerability() ? "O" : "X").append(" |\n"));
        return md.toString();
    }

    public static void writeHoldoutDetail(Path dir, String markdown) {
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("holdout-detail.md"), markdown, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void write(Path dir, String markdown, String csv) {
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("summary.md"), markdown, StandardCharsets.UTF_8);
            // 엑셀에서 한글이 깨지지 않게 BOM을 붙인다
            Files.writeString(dir.resolve("results.csv"), "﻿" + csv, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String modeKo(SearchMode m) {
        return switch (m) {
            case BM25 -> "BM25";
            case VECTOR -> "벡터";
            case HYBRID -> "하이브리드(RRF)";
        };
    }

    private static String frac(int a, int b) {
        return b == 0 ? "-" : a + "/" + b;
    }

    // ───────── README 평가 표(자동 생성, 레드팀 2단계) ─────────

    public static final String README_START = "<!-- eval-table:start (./gradlew eval이 docs/eval/results-latest.md에서 자동 생성) -->";
    public static final String README_END = "<!-- eval-table:end -->";

    private static final java.util.regex.Pattern SECTION = java.util.regex.Pattern.compile("^## (.+)$");
    private static final java.util.regex.Pattern HYBRID_ON =
            java.util.regex.Pattern.compile("^\\| 하이브리드\\(RRF\\) \\| 켬 \\| (.+) \\|$");

    /**
     * results-latest.md(평가 요약)에서 README용 표를 만든다. 세트마다 하이브리드(동의어 켬) 행과 끝까지 실행 표의
     * 라우팅·도구와 다른 숫자를 옮긴다. README 표가 평가 결과와 어긋나지 않도록 eval이 이 함수로 README를 갱신하고,
     * 테스트(ReadmeEvalTableTest)가 같은 함수로 다시 만들어 비교한다.
     */
    public static String readmeTable(String resultsMarkdown) {
        StringBuilder out = new StringBuilder();
        out.append("| 세트 | hit@1 | MRR | 답할지 말지 | 근거 없음 거절 | 답했고 1위가 정답 | 라우팅 | 도구와 다른 숫자 |\n");
        out.append("|---|---|---|---|---|---|---|---|\n");
        String section = null;
        String[] hybrid = null;
        String routing = null;
        String mismatch = null;
        for (String line : (resultsMarkdown + "\n## 끝").split("\n")) {
            var sm = SECTION.matcher(line);
            if (sm.find()) {
                if (section != null && hybrid != null) {
                    out.append("| ").append(section).append(" | ").append(hybrid[0]).append(" | ").append(hybrid[3])
                            .append(" | ").append(hybrid[5]).append(" | ").append(hybrid[4]).append(" | ")
                            .append(hybrid.length > 6 ? hybrid[6] : "-").append(" | ").append(routing).append(" | ")
                            .append(mismatch).append(" |\n");
                }
                section = sm.group(1).replace(", 조정에 쓰지 않음. E11 이후 재측정은 실패 유형을 본 뒤라 깨끗한 일반화 수치가 아님", ", 조정 후 재측정");
                hybrid = null;
                routing = null;
                mismatch = null;
                continue;
            }
            var hm = HYBRID_ON.matcher(line);
            if (hm.find() && hybrid == null) {
                hybrid = hm.group(1).split(" \\| ");
            } else if (line.startsWith("| 라우팅 정확도 |")) {
                routing = line.split("\\|")[2].strip();
            } else if (line.startsWith("| 도구와 다른 숫자를 말한 횟수 |")) {
                mismatch = line.split("\\|")[2].strip().replace("**", "").replace(" (목표 0)", "");
            }
        }
        return out.toString();
    }

    /** README의 표시 구간을 새 표로 바꾼다. 구간이 없으면 그대로 돌려준다. */
    public static String replaceReadmeBlock(String readme, String table) {
        int a = readme.indexOf(README_START);
        int b = readme.indexOf(README_END);
        if (a < 0 || b < a) {
            return readme;
        }
        return readme.substring(0, a + README_START.length()) + "\n" + table + readme.substring(b);
    }

    /** README에서 표시 구간 안의 표만 꺼낸다(없으면 null). */
    public static String readmeBlock(String readme) {
        int a = readme.indexOf(README_START);
        int b = readme.indexOf(README_END);
        return a < 0 || b < a ? null : readme.substring(a + README_START.length() + 1, b);
    }
}
