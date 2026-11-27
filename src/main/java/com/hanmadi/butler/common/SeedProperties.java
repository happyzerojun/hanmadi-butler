package com.hanmadi.butler.common;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 시드 경로와 기동 시 적재 정책. 경로는 저장소 기준 상대 경로가 기본이라 OS와 무관하다.
 * onStartup: IF_EMPTY(단지가 없을 때만 적재), ALWAYS(매번 초기화), NEVER.
 */
@ConfigurationProperties(prefix = "app.seed")
public record SeedProperties(Path dir, OnStartup onStartup) {

    public enum OnStartup { IF_EMPTY, ALWAYS, NEVER }

    public SeedProperties {
        if (dir == null) {
            dir = Path.of("seed");
        }
        if (onStartup == null) {
            onStartup = OnStartup.IF_EMPTY;
        }
    }

    public Path docsDir() { return dir.resolve("docs"); }
    public Path complexFile() { return dir.resolve("complex.json"); }
    public Path energyCsv() { return dir.resolve("energy/energy_household_101-1203.csv"); }
    public Path testQuestions() { return dir.resolve("eval/eval_questions.md"); }
    public Path devQuestions() { return dir.resolve("eval/dev_questions.md"); }
    public Path holdoutQuestions() { return dir.resolve("eval/holdout_questions.md"); }
    public Path userDictionary() { return dir.resolve("search/userdict.txt"); }
    public Path synonyms() { return dir.resolve("search/synonyms.txt"); }
    public Path colloquialSynonyms() { return dir.resolve("search/synonyms_colloquial.txt"); }
    public Path colloquialUserDictionary() { return dir.resolve("search/userdict_colloquial.txt"); }
    public Path dev2Questions() { return dir.resolve("eval/dev2_questions.md"); }
    public Path dev3Questions() { return dir.resolve("eval/dev3_questions.md"); }
    public Path genericTerms() { return dir.resolve("search/generic_terms.txt"); }
}
