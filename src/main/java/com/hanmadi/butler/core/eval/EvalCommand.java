package com.hanmadi.butler.core.eval;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.eval.EvalEnums.SearchMode;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.eval.EvalRunner.Config;
import com.hanmadi.butler.core.eval.EvalRunner.Summary;
import com.hanmadi.butler.core.search.AnswerabilityGate;

/**
 * ./gradlew eval 로 실행되는 평가 명령(app.eval.run=true). 두 세트 × (BM25 끔/켬, 벡터, 하이브리드 끔/켬)을 돌리고
 * summary.md·results.csv를 쓴 뒤 앱을 끝낸다. 시드 적재(@Order 기본값)보다 뒤에 돈다.
 */
@Component
@Order(100)
@ConditionalOnProperty(name = "app.eval.run", havingValue = "true")
public class EvalCommand implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalCommand.class);

    private final EvalRunner runner;
    private final AnswerabilityGate gate;
    private final Clock clock;
    private final Path outputDir;
    private final String changed;
    private final ConfigurableApplicationContext context;
    private final EvalQuestionRepository questions;
    private final boolean publish;
    private final com.hanmadi.butler.core.llm.LlmGateway llm;

    public EvalCommand(EvalRunner runner, AnswerabilityGate gate, Clock clock, ConfigurableApplicationContext context,
                       EvalQuestionRepository questions, com.hanmadi.butler.core.llm.LlmGateway llm,
                       @Value("${app.eval.output-dir:build/eval}") Path outputDir,
                       @Value("${app.eval.changed:}") String changed,
                       @Value("${app.eval.publish:false}") boolean publish) {
        this.publish = publish;
        this.llm = llm;
        this.runner = runner;
        this.gate = gate;
        this.clock = clock;
        this.outputDir = outputDir;
        this.changed = changed;
        this.context = context;
        this.questions = questions;
    }

    @Override
    public void run(ApplicationArguments args) {
        String commit = gitCommit();
        List<Summary> all = new ArrayList<>();
        boolean hasHoldout = !questions.findBySplitOrderById(Split.HOLDOUT).isEmpty();
        for (Split split : Split.values()) {
            if ((split == Split.HOLDOUT && !hasHoldout)
                    || ((split == Split.DEV2 || split == Split.DEV3) && questions.findBySplitOrderById(split).isEmpty())) {
                continue;
            }
            all.add(runner.run(new Config(split, SearchMode.BM25, false, changed, null, commit)));
            all.add(runner.run(new Config(split, SearchMode.BM25, true, changed, null, commit)));
            all.add(runner.run(new Config(split, SearchMode.VECTOR, false, changed, null, commit)));
            all.add(runner.run(new Config(split, SearchMode.HYBRID, false, changed, null, commit)));
            all.add(runner.run(new Config(split, SearchMode.HYBRID, true, changed, null, commit)));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Path dir = outputDir.resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        EvalReport.write(dir, EvalReport.markdown(all, now, commit, gate.props().toString()), EvalReport.csv(all));
        EvalReport.write(outputDir.resolve("latest"), EvalReport.markdown(all, now, commit, gate.props().toString()),
                EvalReport.csv(all));
        if (hasHoldout) {
            String detail = EvalReport.holdoutDetail(all);
            EvalReport.writeHoldoutDetail(dir, detail);
            EvalReport.writeHoldoutDetail(outputDir.resolve("latest"), detail);
        }
        if (publish) {
            publish(EvalReport.markdown(all, now, commit, gate.props().toString()), EvalReport.csv(all));
        }
        if (llm.mode() == com.hanmadi.butler.core.llm.LlmModels.Mode.RECORD) {
            // ./gradlew eval -Pllm=record: 평가 문항의 모델 답을 녹화해 seed/recordings로 내보낸다(커밋하면 현장 PC에서 replay)
            log.info("LLM 녹화본 {}건을 seed/recordings로 내보냈다", llm.exportRecordings());
        }
        log.info("평가 완료: {}", dir.toAbsolutePath());
        if (Boolean.getBoolean("app.eval.exit")) {
            System.exit(SpringApplication.exit(context));
        }
    }

    private static String gitCommit() {
        try {
            Process p = new ProcessBuilder("git", "rev-parse", "--short", "HEAD").redirectErrorStream(true).start();
            try (var r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line = r.readLine();
                return p.waitFor() == 0 ? line : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** docs/eval/results-latest.{md,csv}와 README 평가 표를 함께 갱신한다(손으로 옮기다 숫자가 어긋나지 않게). */
    private void publish(String markdown, String csv) {
        try {
            Path docs = Path.of("docs/eval");
            EvalReport.write(docs, markdown, csv);
            java.nio.file.Files.move(docs.resolve("summary.md"), docs.resolve("results-latest.md"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            java.nio.file.Files.move(docs.resolve("results.csv"), docs.resolve("results-latest.csv"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Path readme = Path.of("README.md");
            if (java.nio.file.Files.exists(readme)) {
                String r = java.nio.file.Files.readString(readme, StandardCharsets.UTF_8);
                java.nio.file.Files.writeString(readme, EvalReport.replaceReadmeBlock(r, EvalReport.readmeTable(markdown)),
                        StandardCharsets.UTF_8);
            }
            log.info("docs/eval/results-latest.md·csv와 README 평가 표를 갱신했다");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
