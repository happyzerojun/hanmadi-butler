package com.hanmadi.butler.domain.energy;

import java.time.YearMonth;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * "이번 달 전기 왜 많이 나왔어?" 같은 에너지 질문에서 월·종류를 뽑는다(규칙 기반, LLM 없음).
 * "이번 달"은 데모 기준월이다(설계 D7).
 */
@Component
public class EnergyRequestParser {

    private static final Pattern TYPE = Pattern.compile("(전기|전력|가스|수도|물\\s*사용)");
    private static final Pattern ASK = Pattern.compile(
            "(사용량|얼마|많이|적게|나왔|나와|썼|쓴|요금|늘었|줄었|비교|평균|kWh|킬로와트)");
    private static final Pattern MONTH = Pattern.compile("(작년\\s*)?(\\d{1,2})\\s*월");

    public record Parsed(YearMonth month, EnergyType type) {
    }

    /** 우리 집 사용량을 묻는 질문인가. "냉장고 전기 아끼는 방법"은 문서 질문이다. */
    public boolean isUsageQuestion(String text) {
        return TYPE.matcher(text).find() && ASK.matcher(text).find();
    }

    public Parsed parse(String text, YearMonth current) {
        EnergyType type = EnergyType.ELECTRICITY;
        Matcher t = TYPE.matcher(text);
        if (t.find()) {
            String w = t.group(1);
            if (w.equals("가스")) type = EnergyType.GAS;
            else if (w.equals("수도") || w.startsWith("물")) type = EnergyType.WATER;
        }
        YearMonth month = current;
        if (text.contains("지난달") || text.contains("지난 달") || text.contains("저번 달") || text.contains("저번달")) {
            month = current.minusMonths(1);
        } else {
            Matcher m = MONTH.matcher(text);
            if (m.find()) {
                int mm = Integer.parseInt(m.group(2));
                if (mm >= 1 && mm <= 12) {
                    YearMonth candidate = YearMonth.of(current.getYear(), mm);
                    if (candidate.isAfter(current)) {
                        candidate = candidate.minusYears(1);
                    }
                    if (m.group(1) != null && !candidate.isBefore(YearMonth.of(current.getYear(), 1))) {
                        candidate = candidate.minusYears(1);
                    }
                    month = candidate;
                }
            }
        }
        return new Parsed(month, type);
    }
}
