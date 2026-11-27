package com.hanmadi.butler.domain.energy;

import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.core.assistant.AssistantModels.Citation;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.AssistantModels.ToolCall;
import com.hanmadi.butler.core.assistant.DomainHandler;
import com.hanmadi.butler.core.ingest.DocChunk;
import com.hanmadi.butler.core.ingest.DocChunkRepository;
import com.hanmadi.butler.core.ingest.DocRepository;
import com.hanmadi.butler.core.search.LineHighlighter;
import com.hanmadi.butler.domain.energy.EnergyQueryService.EnergyUsageResult;
import com.hanmadi.butler.domain.energy.EnergyQueryService.NoDataException;

/**
 * 에너지 질문(FR-04, FR-05, 장면 B). 숫자는 get_energy_usage 도구가 계산하고, 절감 방법은 09 문서를 인용한다.
 * 원인은 단정하지 않는다. 문서에 있는 내용만 "이런 내용이 있어요"로 보여 준다.
 */
@Component
public class EnergyChatHandler implements DomainHandler {

    public static final String FOOTER = "숫자는 도구가 계산했어요. 모델이 만든 값이 아니에요.";
    static final String SAVING_DOC_NO = "09";
    static final long COMPLEX_ID = 1L;

    private final EnergyRequestParser parser;
    private final EnergyQueryService energy;
    private final DocRepository docs;
    private final DocChunkRepository chunks;
    private final LineHighlighter highlighter;
    private final Clock clock;
    private final ObjectMapper om;

    public EnergyChatHandler(EnergyRequestParser parser, EnergyQueryService energy, DocRepository docs,
                             DocChunkRepository chunks, LineHighlighter highlighter, Clock clock, ObjectMapper om) {
        this.parser = parser;
        this.energy = energy;
        this.docs = docs;
        this.chunks = chunks;
        this.highlighter = highlighter;
        this.clock = clock;
        this.om = om;
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public boolean matches(String question) {
        return parser.isUsageQuestion(question);
    }

    @Override
    public HandlerResult handle(String question, Long householdId) {
        var p = parser.parse(question, YearMonth.now(clock));
        long t0 = System.nanoTime();
        var args = om.createObjectNode().put("month", p.month().toString()).put("type", p.type().name());
        EnergyUsageResult r;
        try {
            r = energy.usage(householdId, p.month(), p.type());
        } catch (NoDataException e) {
            var tc = new ToolCall("get_energy_usage", args, om.createObjectNode().put("error", e.getMessage()),
                    ms(t0));
            String answer = monthLabel(p.month()) + " " + p.type().korean() + " 사용량 데이터가 없어요.";
            return new HandlerResult(Route.ENERGY, answer, List.of(), List.of(tc), null, null, FOOTER, true, null,
                    List.of(Evidence.question(question), Evidence.tool("get_energy_usage · 요청", args.toString())));
        }
        var tc = new ToolCall("get_energy_usage", args, om.valueToTree(r), ms(t0));

        StringBuilder a = new StringBuilder();
        a.append(monthLabel(p.month())).append(' ').append(r.typeKorean()).append(" 사용량은 ")
                .append(r.value().toPlainString()).append(r.unit()).append("예요.");
        List<String> parts = new ArrayList<>();
        if (r.vsPrevMonthPct() != null) {
            parts.add("전월(" + monthLabel(YearMonth.parse(r.prevMonth())) + " " + r.prevValue().toPlainString()
                    + r.unit() + ")보다 " + compare(r.vsPrevMonthPct()));
        }
        if (r.vsPeerPct() != null) {
            parts.add("같은 " + r.peerAreaBand() + "㎡대 평균(" + r.peerValue().toPlainString() + r.unit() + ")보다 "
                    + compare(r.vsPeerPct()));
        }
        for (String part : parts) {
            a.append('\n').append(part).append('.');
        }

        List<Citation> citations = new ArrayList<>();
        DocChunk tips = savingTips(p.type());
        boolean higher = (r.vsPrevMonthPct() != null && r.vsPrevMonthPct() > 0)
                || (r.vsPeerPct() != null && r.vsPeerPct() > 0);
        if (tips != null && higher) {
            // 원인은 단정하지 않는다(FR-05). 절감 안내 문서에서 질문과 가장 가까운 줄을 그대로 인용하고,
            // 나머지 절감 방법은 아래 근거 카드로 보여 준다.
            int line = highlighter.bestLine(question, tips.getText());
            String quote = tips.getText().lines().toList().get(Math.max(line, 0))
                    .replaceFirst("^\\s*[-*]\\s*", "").strip();
            a.append("\n원인은 단정할 수 없지만, 에너지 절감 안내에 이런 내용이 있어요.\n“").append(quote)
                    .append("”\n절감 방법은 아래 근거에서 확인해 주세요.");
            citations.add(new Citation(tips.getDoc().getDocNo(), tips.getDoc().getTitle(), tips.getSection(),
                    tips.getText(), line, 1.0));
        }

        Map<String, Object> chart = new LinkedHashMap<>();
        chart.put("type", r.type());
        chart.put("unit", r.unit());
        chart.put("highlightMonth", r.month());
        chart.put("series", r.series());

        // 숫자 검사의 기준: 도구가 계산한 값만(JSON 직렬화 형식과 무관하게 평문으로 넣는다)
        // 숫자마다 출처 라벨을 붙인다(화면의 출처 칩). 평문·단위 붙은 형태를 함께 넣는다(숫자 검사는 단위까지 비교).
        String tool = "get_energy_usage · ";
        String series = r.type().name().toLowerCase() + "_" + r.unit().toLowerCase();
        List<Evidence> evidence = new ArrayList<>(List.of(Evidence.question(question),
                Evidence.tool(tool + r.month() + " " + series, plain(r.value()) + " " + plain(r.value()) + r.unit()),
                Evidence.tool(tool + r.prevMonth() + " " + series,
                        plain(r.prevValue()) + " " + plain(r.prevValue()) + r.unit()),
                Evidence.tool(tool + r.month() + " " + r.peerAreaBand() + "㎡대 평균 " + series,
                        plain(r.peerValue()) + " " + plain(r.peerValue()) + r.unit()),
                Evidence.tool(tool + "전월 대비 증감률", r.vsPrevMonthPct() + " " + r.vsPrevMonthPct() + "%"),
                Evidence.tool(tool + "같은 평형 평균 대비 증감률", r.vsPeerPct() + " " + r.vsPeerPct() + "%"),
                Evidence.tool(tool + "평형대", r.peerAreaBand() + " " + r.peerAreaBand() + "㎡"),
                Evidence.tool(tool + "조회 월 " + r.month(), r.month() + " " + monthLabel(p.month())),
                Evidence.tool(tool + "전월 " + r.prevMonth(), String.valueOf(r.prevMonth()) + " "
                        + (r.prevMonth() == null ? "" : monthLabel(YearMonth.parse(r.prevMonth()))))));
        citations.forEach(c -> evidence.addAll(Evidence.citation(c)));
        return new HandlerResult(Route.ENERGY, a.toString(), citations, List.of(tc), null, chart, FOOTER, false,
                null, evidence);
    }

    private DocChunk savingTips(EnergyType type) {
        String key = switch (type) {
            case ELECTRICITY -> "전기";
            case GAS -> "가스";
            case WATER -> "수도";
        };
        return docs.findByComplexIdAndDocNo(COMPLEX_ID, SAVING_DOC_NO)
                .flatMap(d -> chunks.findByDocOrderByOrdinal(d).stream()
                        .filter(c -> c.getSection() != null && c.getSection().contains(key)).findFirst())
                .orElse(null);
    }

    static String compare(int pct) {
        if (pct > 0) return pct + "% 많아요";
        if (pct < 0) return (-pct) + "% 적어요";
        return "같아요";
    }

    private static String plain(java.math.BigDecimal v) {
        return v == null ? "" : v.toPlainString();
    }

    static String monthLabel(YearMonth m) {
        return m.getYear() + "년 " + m.getMonthValue() + "월";
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }
}
