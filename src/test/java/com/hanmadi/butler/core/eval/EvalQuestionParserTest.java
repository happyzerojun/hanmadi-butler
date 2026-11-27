package com.hanmadi.butler.core.eval;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.Split;

/** 블라인드 파일 형식 확인. 실제 블라인드 파일(seed/eval/holdout_questions.md)은 읽지 않고 임시 파일로만 검사한다. */
class EvalQuestionParserTest {

    @TempDir Path tmp;

    @Test
    void 블라인드_형식을_읽는다() throws Exception {
        Path f = tmp.resolve("holdout.md");
        Files.writeString(f, """
                | # | 질문 | 정답 문서 | 유형 |
                |---|---|---|---|
                | H1 | 형식 확인용 질문 하나 | 03 | 문서 |
                | 2 | 형식 확인용 질문 둘 | 없음 | 근거 없음 |
                """, StandardCharsets.UTF_8);
        var qs = new EvalQuestionParser().parse(f, Split.HOLDOUT);
        assertThat(qs).hasSize(2);
        assertThat(qs.get(0).getCode()).isEqualTo("H1");
        assertThat(qs.get(0).getExpectedDocNo()).isEqualTo("03");
        assertThat(qs.get(1).getCode()).isEqualTo("H2");
        assertThat(qs.get(1).getExpectedKind()).isEqualTo(ExpectedKind.NOT_FOUND);
    }

    @Test
    void 빈_틀은_문항_0개다() throws Exception {
        Path f = tmp.resolve("empty.md");
        Files.writeString(f, "| # | 질문 | 정답 문서 | 유형 |\n|---|---|---|---|\n", StandardCharsets.UTF_8);
        assertThat(new EvalQuestionParser().parse(f, Split.HOLDOUT)).isEmpty();
    }
}
