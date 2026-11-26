package com.hanmadi.butler.core.eval;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 문항별 결과. rankOfExpected로 hit@k·MRR을 계산한다(정답이 상위에 없으면 null). */
@Entity
@Table(name = "eval_result")
public class EvalResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id", nullable = false)
    private EvalRun run;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private EvalQuestion question;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "top_doc_nos", nullable = false, columnDefinition = "jsonb")
    private JsonNode topDocNos;

    @Column(name = "rank_of_expected")
    private Integer rankOfExpected;

    @Column(length = 20)
    private String route;

    @Column(nullable = false)
    private boolean cited;

    @Column(name = "answered_notfound", nullable = false)
    private boolean answeredNotFound;

    @Column(name = "number_mismatch", nullable = false)
    private boolean numberMismatch;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    protected EvalResult() {
    }

    public EvalResult(EvalRun run, EvalQuestion question, JsonNode topDocNos, Integer rankOfExpected, String route,
                      boolean cited, boolean answeredNotFound, boolean numberMismatch, Integer latencyMs) {
        this.run = run;
        this.question = question;
        this.topDocNos = topDocNos;
        this.rankOfExpected = rankOfExpected;
        this.route = route;
        this.cited = cited;
        this.answeredNotFound = answeredNotFound;
        this.numberMismatch = numberMismatch;
        this.latencyMs = latencyMs;
    }

    public Long getId() { return id; }
    public EvalRun getRun() { return run; }
    public EvalQuestion getQuestion() { return question; }
    public JsonNode getTopDocNos() { return topDocNos; }
    public Integer getRankOfExpected() { return rankOfExpected; }
    public String getRoute() { return route; }
    public boolean isCited() { return cited; }
    public boolean isAnsweredNotFound() { return answeredNotFound; }
    public boolean isNumberMismatch() { return numberMismatch; }
    public Integer getLatencyMs() { return latencyMs; }
}
