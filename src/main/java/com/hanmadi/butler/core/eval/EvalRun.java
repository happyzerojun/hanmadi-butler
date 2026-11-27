package com.hanmadi.butler.core.eval;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;
import com.hanmadi.butler.core.eval.EvalEnums.LlmMode;
import com.hanmadi.butler.core.eval.EvalEnums.SearchMode;
import com.hanmadi.butler.core.eval.EvalEnums.Split;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 평가 1회 실행. config.changed에 이전 실행 대비 바꾼 항목 1개를 적는다(설계 8.3). */
@Entity
@Table(name = "eval_run")
public class EvalRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Split split;

    @Enumerated(EnumType.STRING)
    @Column(name = "search_mode", nullable = false, length = 10)
    private SearchMode searchMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "llm_mode", nullable = false, length = 10)
    private LlmMode llmMode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private JsonNode config;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "baseline_run_id")
    private EvalRun baseline;

    @Column(name = "git_commit", length = 40)
    private String gitCommit;

    protected EvalRun() {
    }

    public EvalRun(LocalDateTime startedAt, Split split, SearchMode searchMode, LlmMode llmMode, JsonNode config,
                   EvalRun baseline, String gitCommit) {
        this.startedAt = startedAt;
        this.split = split;
        this.searchMode = searchMode;
        this.llmMode = llmMode;
        this.config = config;
        this.baseline = baseline;
        this.gitCommit = gitCommit;
    }

    public void finish(LocalDateTime now) {
        this.finishedAt = now;
    }

    public Long getId() { return id; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public LocalDateTime getFinishedAt() { return finishedAt; }
    public Split getSplit() { return split; }
    public SearchMode getSearchMode() { return searchMode; }
    public LlmMode getLlmMode() { return llmMode; }
    public JsonNode getConfig() { return config; }
    public EvalRun getBaseline() { return baseline; }
    public String getGitCommit() { return gitCommit; }
}
