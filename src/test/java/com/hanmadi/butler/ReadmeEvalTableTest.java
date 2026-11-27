package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import com.hanmadi.butler.core.eval.EvalReport;

/** README 평가 표가 docs/eval/results-latest.md와 같은 숫자인지 확인한다(손으로 옮기다 어긋나지 않게). */
class ReadmeEvalTableTest {

    @Test
    void README_평가_표는_최신_평가_결과에서_만든_표와_같다() throws IOException {
        String readme = Files.readString(Path.of("README.md"), StandardCharsets.UTF_8);
        String results = Files.readString(Path.of("docs/eval/results-latest.md"), StandardCharsets.UTF_8);

        String block = EvalReport.readmeBlock(readme);
        assertThat(block).as("README에 eval-table 표시 구간이 있어야 한다").isNotNull();
        assertThat(block).as("./gradlew eval을 다시 돌리면 README 표가 갱신된다")
                .isEqualTo(EvalReport.readmeTable(results));
        assertThat(block).contains("시험 세트(TEST)", "검증 세트(DEV)");
    }
}
