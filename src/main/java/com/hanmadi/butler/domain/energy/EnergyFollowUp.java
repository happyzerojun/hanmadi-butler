package com.hanmadi.butler.domain.energy;

import java.time.Clock;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.AssistantModels.HandlerResult;
import com.hanmadi.butler.core.assistant.AssistantModels.Route;
import com.hanmadi.butler.core.assistant.FollowUp;

/**
 * 에너지 이어서 말하기: 전기 사용량 답 뒤의 "가스는?", "수도는?", "지난달은?", "7월은?"을 앞 질문의 달·종류와 합친다.
 */
@Component
public class EnergyFollowUp implements FollowUp {

    private static final Pattern SHORT = Pattern.compile(
            "^\\s*(그럼\\s*)?(전기|가스|수도|물|지난\\s*달|저번\\s*달|\\d{1,2}\\s*월)\\s*(은|는|도)?\\s*(요|어때|어때요|얼마야|얼마)?\\s*\\??\\s*$");

    private final EnergyRequestParser parser;
    private final Clock clock;

    public EnergyFollowUp(EnergyRequestParser parser, Clock clock) {
        this.parser = parser;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "energy";
    }

    @Override
    public Optional<String> rewrite(String question, Map<String, Object> memory) {
        if (memory.isEmpty() || parser.isUsageQuestion(question) || !SHORT.matcher(question).matches()) {
            return Optional.empty();
        }
        YearMonth lastMonth = (YearMonth) memory.get("month");
        EnergyType lastType = (EnergyType) memory.get("type");
        boolean namesType = question.matches(".*(전기|가스|수도|물).*");
        boolean namesMonth = question.matches(".*(지난\\s*달|저번\\s*달|\\d{1,2}\\s*월).*");
        YearMonth current = YearMonth.now(clock);
        EnergyType type = namesType ? parser.parse(question, current).type() : lastType;
        YearMonth month = namesMonth ? parser.parse(question, lastMonth).month() : lastMonth;
        if (namesMonth && month.isAfter(current)) {
            month = month.minusYears(1);
        }
        return Optional.of(month.getYear() + "년 " + month.getMonthValue() + "월 " + type.korean() + " 사용량은?");
    }

    @Override
    public void remember(String effectiveQuestion, HandlerResult result, Map<String, Object> memory) {
        if (result.route() != Route.ENERGY) {
            memory.clear();
            return;
        }
        var p = parser.parse(effectiveQuestion, YearMonth.now(clock));
        memory.put("month", p.month());
        memory.put("type", p.type());
    }
}
