package com.hanmadi.butler.domain.defect;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.core.assistant.AssistantModels.Citation;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.AssistantModels.ToolCall;
import com.hanmadi.butler.core.assistant.DomainHandler;
import com.hanmadi.butler.core.search.LineHighlighter;
import com.hanmadi.butler.domain.defect.DefectService.Card;

/**
 * 하자보수 AS 접수 요청(선택 기능 5). request_defect_repair 도구를 미리보기로만 부르고, 접수 확정은 카드 승인으로만 한다.
 * 연락 기한·하자담보 기간·긴급 연락처는 모두 10번 문서에서 읽어 근거와 함께 보여 준다.
 */
@Component
public class DefectChatHandler implements DomainHandler {

    private final DefectRequestParser parser;
    private final DefectService defects;
    private final LineHighlighter highlighter;
    private final ObjectMapper om;

    public DefectChatHandler(DefectRequestParser parser, DefectService defects, LineHighlighter highlighter,
                             ObjectMapper om) {
        this.parser = parser;
        this.defects = defects;
        this.highlighter = highlighter;
        this.om = om;
    }

    @Override
    public int order() {
        return 5;
    }

    @Override
    public boolean matches(String question) {
        return parser.isRequest(question);
    }

    @Override
    public HandlerResult handle(String question, Long householdId) {
        var p = parser.parse(question);
        long t0 = System.nanoTime();
        var args = om.createObjectNode().put("category", p.category()).put("location", p.location())
                .put("description", question).put("urgent", p.urgent()).put("confirm", false);
        Card card = defects.preview(householdId, p.category(), p.location(), question, p.urgent());
        var tc = new ToolCall("request_defect_repair", args, om.valueToTree(card), (System.nanoTime() - t0) / 1_000_000);

        String what = (p.location() == null ? "" : p.location() + " ") + p.category();
        StringBuilder a = new StringBuilder();
        a.append(what).append(" 하자로 AS를 접수할까요?\n접수하면 영업일 기준 ").append(card.businessDays())
                .append("일 이내(").append(dateLabel(card.contactBy())).append("까지) 담당자가 방문 일정을 연락해요.");
        if (card.urgent() && card.emergencyLine() != null) {
            a.append("\n누수처럼 급한 상황이면 24시간 관리사무소 당직실(내선 100)로 바로 연락해 주세요.");
        }
        if (card.warranty() != null) {
            a.append("\n안내 문서 기준 하자담보 책임 기간은 ").append(card.warranty()).append("이에요.");
        }

        List<Citation> citations = new ArrayList<>();
        defects.policyChunk().ifPresent(c -> citations.add(new Citation(c.getDoc().getDocNo(), c.getDoc().getTitle(),
                c.getSection(), c.getText(), highlighter.bestLine(question + " 접수 연락", c.getText()), 1.0)));

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("kind", "defect");
        view.put("card", card);

        List<Evidence> evidence = new ArrayList<>(List.of(Evidence.question(question),
                Evidence.tool("request_defect_repair · 연락 기한", dateLabel(card.contactBy())),
                Evidence.tool("request_defect_repair · 영업일", card.businessDays() + "일")));
        citations.forEach(c -> evidence.addAll(Evidence.citation(c)));
        return new HandlerResult(Route.DEFECT, a.toString(), citations, List.of(tc), view, null, null, false, null,
                evidence);
    }

    static String dateLabel(LocalDate d) {
        return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일("
                + d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }
}
