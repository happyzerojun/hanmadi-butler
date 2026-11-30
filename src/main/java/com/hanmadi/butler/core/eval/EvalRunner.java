package com.hanmadi.butler.core.eval;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.core.assistant.AnswerComposer;
import com.hanmadi.butler.core.assistant.AssistantModels.AnswerSource;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.core.assistant.NumberGuard;
import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.LlmMode;
import com.hanmadi.butler.core.eval.EvalEnums.SearchMode;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.core.llm.LlmModels;
import com.hanmadi.butler.core.search.AnswerabilityGate;
import com.hanmadi.butler.core.search.HybridRetriever;
import com.hanmadi.butler.core.search.HybridRetriever.Options;
import com.hanmadi.butler.core.search.ScoredChunk;

/**
 * 평가 러너(FR-10, 설계 8장). 한 번 실행 = (세트, 검색 방식, 동의어) 하나.
 * 검색 지표(hit@k, MRR, 근거 없음 정확도)는 지정한 검색 방식으로, 끝까지 지표(라우팅, 인용, 숫자 검사)는
 * 실제 대화 흐름(ChatService.route, 하이브리드)으로 잰다. LLM은 쓰지 않는다(llmMode=NONE, 템플릿 답변).
 */
@Service
public class EvalRunner {

    private final EvalQuestionRepository questions;
    private final EvalRunRepository runs;
    private final EvalResultRepository results;
    private final HybridRetriever retriever;
    private final AnswerabilityGate gate;
    private final ChatService chat;
    private final NumberGuard guard;
    private final AnswerComposer composer;
    private final LlmGateway llm;
    private final LlmModels.Props llmProps;
    private final Clock clock;
    private final ObjectMapper om;

    private final com.hanmadi.butler.core.assistant.GrayZoneJudge grayZone;

    public EvalRunner(EvalQuestionRepository questions, EvalRunRepository runs, EvalResultRepository results,
                      HybridRetriever retriever, AnswerabilityGate gate, ChatService chat, NumberGuard guard,
                      AnswerComposer composer, LlmGateway llm, LlmModels.Props llmProps, Clock clock,
                      ObjectMapper om, com.hanmadi.butler.core.assistant.GrayZoneJudge grayZone) {
        this.grayZone = grayZone;
        this.composer = composer;
        this.llm = llm;
        this.llmProps = llmProps;
        this.questions = questions;
        this.runs = runs;
        this.results = results;
        this.retriever = retriever;
        this.gate = gate;
        this.chat = chat;
        this.guard = guard;
        this.clock = clock;
        this.om = om;
    }

    public record Config(Split split, SearchMode mode, boolean synonyms, String changed, Long baselineRunId,
                         String gitCommit) {
    }

    /** 문항 한 개의 결과(표·CSV 한 줄). */
    public record Row(String code, String question, String expected, List<String> topDocs, Integer rank,
                      boolean answered, boolean correctAnswerability, Route route, boolean routeOk, boolean cited,
                      boolean numberMismatch, long latencyMs, AnswerSource answerSource, long inputTokens,
                      long outputTokens, double costUsd, boolean llmDrafted, boolean guardCaught) {
    }

    /**
     * @param docN           정답 문서가 있는 문항 수
     * @param notFoundN      근거 없음 문항 수
     * @param toolN          에너지 도구 문항 수
     * @param answeredTop1   답한 문서 문항 중 검색 1위 문서가 정답인 문항 수(게이트는 통과했지만 엉뚱한 근거를 대는 경우를 드러냄)
     * @param llmDrafts      모델이 실제로 문장 초안을 쓴 문항 수(live·replay. 템플릿만 쓰면 0)
     * @param guardCaught    그 초안 중 사실 검사(NumberGuard)가 근거 없는 값으로 막아 템플릿으로 바꾼 수
     */
    public record Summary(Long runId, Config config, int docN, int hit1, int hit3, int hit5, double mrr,
                          int notFoundN, int notFoundCorrect, int answerabilityCorrect, int answerabilityN,
                          int citedOfAnswered, int answeredDocN, int answeredTop1, int toolN, int routeCorrect,
                          int routeN,
                          int numberMismatches, long p50Ms, long p95Ms, int llmAnswers, long inputTokens,
                          long outputTokens, double costUsd, int llmDrafts, int guardCaught, List<Row> rows) {
    }

    @Transactional
    public Summary run(Config cfg) {
        LocalDateTime now = LocalDateTime.now(clock);
        var configJson = om.createObjectNode().put("synonyms", cfg.synonyms())
                .put("changed", cfg.changed() == null ? "" : cfg.changed());
        configJson.set("gate", om.valueToTree(gate.props()));
        LlmMode llmMode = switch (llm.mode()) {
            case LIVE -> LlmMode.LIVE;
            case RECORD -> LlmMode.RECORD;
            case REPLAY -> LlmMode.REPLAY;
        };
        EvalRun run = runs.save(new EvalRun(now, cfg.split(), cfg.mode(), llmMode, configJson,
                cfg.baselineRunId() == null ? null : runs.findById(cfg.baselineRunId()).orElse(null),
                cfg.gitCommit()));

        List<Row> rows = new ArrayList<>();
        for (EvalQuestion q : questions.findBySplitOrderById(cfg.split())) {
            long t0 = System.nanoTime();
            var retrieval = retriever.retrieve(1L, q.getText(), 20, new Options(cfg.mode(), cfg.synonyms()));
            List<String> docs = new ArrayList<>(new LinkedHashSet<>(retrieval.ranked().stream()
                    .map(ScoredChunk::docNo).toList()));
            Integer rank = null;
            if (q.getExpectedDocNo() != null) {
                int i = docs.indexOf(q.getExpectedDocNo());
                rank = i < 0 ? null : i + 1;
            }
            boolean answered = gate.judge(q.getText(), retrieval).answerable();

            HandlerResult h = chat.route(q.getText(), 1L);
            if (!answered && grayZone.enabled() && cfg.mode() == SearchMode.HYBRID && cfg.synonyms()
                    && h.route() == Route.DOCS && !h.notFound()) {
                // E10을 켰을 때: 실제 대화 경로(기본 하이브리드)에서 모델 2차 판정으로 답한 경우를 "답함"으로 센다.
                answered = true;
            }
            AnswerComposer.Composed composed = composer.compose(q.getText(), h);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            Route expectedRoute = q.getExpectedKind() == ExpectedKind.TOOL ? Route.ENERGY : Route.DOCS;
            boolean routeOk = h.route() == expectedRoute;
            boolean correctAnswerability = switch (q.getExpectedKind()) {
                case DOC -> answered;
                case NOT_FOUND -> !answered;
                case TOOL -> true;
            };
            boolean cited = !h.citations().isEmpty();
            // 템플릿 초안은 근거 원문만으로, 최종 답(LLM일 수 있음)은 composer의 검사로 판정한다.
            boolean mismatch = !guard.check(h.answer(), h.evidence()).passed() || !composed.numberCheck().passed();
            double cost = LlmModels.costUsd(llmProps, composed.inputTokens(), composed.outputTokens());
            rows.add(new Row(q.getCode(), q.getText(),
                    q.getExpectedKind() == ExpectedKind.DOC ? q.getExpectedDocNo()
                            : q.getExpectedKind() == ExpectedKind.NOT_FOUND ? "없음" : "도구",
                    docs.subList(0, Math.min(5, docs.size())), rank, answered, correctAnswerability, h.route(),
                    routeOk, cited, mismatch, ms, composed.source(), composed.inputTokens(), composed.outputTokens(),
                    cost, composed.llmDraft() != null,
                    composed.llmCheck() != null && !composed.llmCheck().passed()));
            results.save(new EvalResult(run, q, om.valueToTree(docs.subList(0, Math.min(5, docs.size()))), rank,
                    h.route().name(), cited, !answered,
                    mismatch, (int) ms));
        }
        run.finish(LocalDateTime.now(clock));
        return summarize(run.getId(), cfg, rows);
    }

    static Summary summarize(Long runId, Config cfg, List<Row> rows) {
        int docN = 0, h1 = 0, h3 = 0, h5 = 0, nfN = 0, nfOk = 0, ansOk = 0, ansN = 0, cited = 0, answeredDoc = 0;
        int answeredTop1 = 0;
        int toolN = 0, routeOk = 0, mismatches = 0, llmAnswers = 0, llmDrafts = 0, guardCaught = 0;
        long inTok = 0, outTok = 0;
        double mrr = 0, cost = 0;
        List<Long> lat = new ArrayList<>();
        for (Row r : rows) {
            lat.add(r.latencyMs());
            if (r.answerSource() == AnswerSource.LLM) llmAnswers++;
            if (r.llmDrafted()) llmDrafts++;
            if (r.guardCaught()) guardCaught++;
            inTok += r.inputTokens();
            outTok += r.outputTokens();
            cost += r.costUsd();
            if (r.routeOk()) routeOk++;
            if (r.numberMismatch()) mismatches++;
            switch (r.expected()) {
                case "도구" -> toolN++;
                case "없음" -> {
                    nfN++;
                    ansN++;
                    if (!r.answered()) {
                        nfOk++;
                        ansOk++;
                    }
                }
                default -> {
                    docN++;
                    ansN++;
                    if (r.answered()) {
                        ansOk++;
                        answeredDoc++;
                        if (r.cited()) cited++;
                        if (r.rank() != null && r.rank() == 1) answeredTop1++;
                    }
                    if (r.rank() != null) {
                        if (r.rank() == 1) h1++;
                        if (r.rank() <= 3) h3++;
                        if (r.rank() <= 5) h5++;
                        mrr += 1.0 / r.rank();
                    }
                }
            }
        }
        lat.sort(Long::compare);
        long p50 = lat.isEmpty() ? 0 : lat.get((int) Math.floor((lat.size() - 1) * 0.5));
        long p95 = lat.isEmpty() ? 0 : lat.get((int) Math.ceil((lat.size() - 1) * 0.95));
        return new Summary(runId, cfg, docN, h1, h3, h5, docN == 0 ? 0 : mrr / docN, nfN, nfOk, ansOk, ansN, cited,
                answeredDoc, answeredTop1, toolN, routeOk, rows.size(), mismatches, p50, p95, llmAnswers, inTok, outTok, cost,
                llmDrafts, guardCaught, List.copyOf(rows));
    }
}
