package com.hanmadi.butler.core.assistant;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.core.assistant.AssistantModels.Citation;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.AssistantModels.ToolCall;
import com.hanmadi.butler.core.search.AnswerabilityGate;
import com.hanmadi.butler.core.search.AnswerabilityGate.Verdict;
import com.hanmadi.butler.core.search.HybridRetriever;
import com.hanmadi.butler.core.search.HybridRetriever.Options;
import com.hanmadi.butler.core.search.LineHighlighter;
import com.hanmadi.butler.core.search.ScoredChunk;

/**
 * 문서 질의(FR-01, FR-02). search_docs 도구 = 하이브리드 검색 + 찾지 못함 게이트 + 형광펜 줄.
 * 답변은 근거 문장을 그대로 옮긴 템플릿이라 키가 없어도 틀린 숫자가 나올 수 없다(설계 5.2).
 */
@Component
public class DocsAnswerer {

    public static final String NOT_FOUND_TEXT = "정확한 답은 단지 문서에서 찾지 못했어요. 관리사무소에 문의해 주세요.";
    /** 찾지 못함 응답 아래에 링크로만 붙이는 관련 문서 수(결정 1). */
    static final int RELATED = 2;
    static final int SHOWN = 3;

    private final HybridRetriever retriever;
    private final AnswerabilityGate gate;
    private final LineHighlighter highlighter;
    private final ObjectMapper om;
    private final GrayZoneJudge grayZone;

    public DocsAnswerer(HybridRetriever retriever, AnswerabilityGate gate, LineHighlighter highlighter,
                        ObjectMapper om, GrayZoneJudge grayZone) {
        this.grayZone = grayZone;
        this.retriever = retriever;
        this.gate = gate;
        this.highlighter = highlighter;
        this.om = om;
    }

    /**
     * @param related 근거 판정을 통과하지 못했을 때만 채운다. 검색 상위 문단의 문서·섹션(원문 열람용)이며 답 문장에는 쓰지 않는다.
     */
    public record SearchResult(boolean answerable, List<Citation> citations, Verdict verdict, ToolCall toolCall,
                               List<Citation> related) {
    }

    /**
     * 찾지 못함 응답 아래 "관련 있어 보이는 문서" 링크(결정 1). 답을 만들지 않으므로 형광펜(-1)·점수 없이
     * 문서·섹션 제목과 원문만 담는다. 화면은 제목을 링크로 보여 주고, 누르면 원문을 연다.
     */
    public record RelatedDocs(String kind, List<Citation> docs) {
    }

    /** search_docs 도구. 게이트를 통과하지 못하면 citations는 비어 있다. */
    public SearchResult searchDocs(Long complexId, String question) {
        long t0 = System.nanoTime();
        var r = retriever.retrieve(complexId, question, 20, Options.defaults());
        Verdict v = gate.judge(question, r);
        List<Citation> citations = new ArrayList<>();
        List<ScoredChunk> top = r.ranked().subList(0, Math.min(SHOWN, r.ranked().size()));
        GrayZoneJudge.Pick pick = null;
        if (grayZone.isGray(v)) {
            // E10: 회색지대만 모델에게 근거 줄 위치를 묻는다. 줄이 실제로 있을 때만 답한다(없으면 거절 유지).
            pick = grayZone.judge(question, top);
            if (pick != null) {
                v = new Verdict(true, v.topCosine(), v.coverage(), v.coreTerms(), v.missingTerms(),
                        "규칙 판정은 회색지대 → 모델 2차 판정이 근거 줄 P" + (pick.chunkIndex() + 1) + ":L" + (pick.line() + 1)
                                + "을 확인(코드가 줄 존재 검사)");
            }
        }
        if (v.answerable()) {
            // 모델이 고른 문단을 맨 앞에 두고 그 줄에 형광펜을 칠한다.
            List<ScoredChunk> ordered = new ArrayList<>(top);
            if (pick != null && pick.chunkIndex() > 0) {
                ordered.add(0, ordered.remove(pick.chunkIndex()));
            }
            for (int i = 0; i < ordered.size(); i++) {
                ScoredChunk c = ordered.get(i);
                int line = i != 0 ? -1 : pick != null ? pick.line() : highlighter.bestLine(question, c.text(), r.queryVector());
                citations.add(new Citation(c.docNo(), c.docTitle(), c.section(), c.text(), line, c.score()));
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        var args = om.createObjectNode().put("question", question).put("mode", "HYBRID").put("synonyms", true);
        var result = om.createObjectNode();
        result.put("answerable", v.answerable());
        result.set("hits", om.valueToTree(citations.stream()
                .map(c -> new Object[] {c.docNo(), c.section(), Math.round(c.score() * 10000) / 10000.0}).toList()));
        List<Citation> related = new ArrayList<>();
        if (!v.answerable()) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            // 후보는 검색 상위 문단(문서·섹션 기준) 2개. 질문 핵심어가 하나도 없는 문단은 엉뚱한 링크라 뺀다.
            List<ScoredChunk> candidates = new ArrayList<>();
            for (ScoredChunk c : r.ranked()) {
                if (candidates.size() >= RELATED) {
                    break;
                }
                if (seen.add(c.docNo() + "|" + c.section())) {
                    candidates.add(c);
                }
            }
            for (ScoredChunk c : candidates) {
                String text = c.docTitle() + " " + (c.section() == null ? "" : c.section()) + " " + c.text();
                if (gate.mentionsAnyCoreTerm(question, text)) {
                    related.add(new Citation(c.docNo(), c.docTitle(), c.section(), c.text(), -1, 0));
                }
            }
        }
        return new SearchResult(v.answerable(), citations, v, new ToolCall("search_docs", args, result, ms), related);
    }

    public HandlerResult answer(Long complexId, String question) {
        SearchResult s = searchDocs(complexId, question);
        var gateJson = om.valueToTree(s.verdict());
        if (!s.answerable()) {
            // 답 문장·인용·형광펜 없이 관련 문서 링크만 붙인다. 판정과 평가 집계는 그대로 "찾지 못함".
            Object card = s.related().isEmpty() ? null : new RelatedDocs("related", s.related());
            return new HandlerResult(Route.DOCS, NOT_FOUND_TEXT, List.of(), List.of(s.toolCall()), card, null, null,
                    true, gateJson, List.of(Evidence.fixed(NOT_FOUND_TEXT)));
        }
        Citation top = s.citations().get(0);
        String quote = top.highlightLine() >= 0
                ? top.text().lines().toList().get(top.highlightLine())
                : top.text().lines().findFirst().orElse("");
        quote = quote.replaceFirst("^\\s*[-*]\\s*", "").strip();
        String where = top.docTitle() + (top.section() == null ? "" : " · " + top.section());
        String answer = "단지 문서에서 찾았어요.\n“" + quote + "”\n— " + where;
        List<Evidence> evidence = new ArrayList<>();
        evidence.add(Evidence.question(question));
        s.citations().forEach(c -> evidence.addAll(Evidence.citation(c)));
        return new HandlerResult(Route.DOCS, answer, s.citations(), List.of(s.toolCall()), null, null, null, false,
                gateJson, evidence);
    }
}
