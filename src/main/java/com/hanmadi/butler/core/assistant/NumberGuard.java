package com.hanmadi.butler.core.assistant;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.AssistantModels.NumberCheck;

/**
 * 답변 속 숫자가 모두 근거(도구 결과, 인용 문단, 질문, 코드가 만든 초안)에 있는지 검사한다(NFR-03: 도구와 다른 숫자 0).
 * 단위가 붙은 숫자는 단위까지 같아야 한다. 근거에 "9시"만 있을 때 답의 "9일"은 불일치다.
 * 단위가 없는 숫자는 근거의 어떤 숫자와 같으면 통과한다. 쉼표·끝자리 0·"퍼센트"/"%" 표기 차이는 정규화한다.
 */
@Component
public class NumberGuard {

    private static final Pattern NUMBER = Pattern.compile(
            "(\\d[\\d,]*(?:\\.\\d+)?)\\s*(시간|년|월|일|시|분|%|퍼센트|kWh|m3|㎥|㎡|호기|동|호|만\\s*원|천\\s*원|원|명|세|데시벨|도|대|박|회|층|센티미터)?");

    public NumberCheck check(String answer, List<String> evidence) {
        Set<String> withUnit = new HashSet<>();
        Set<String> bare = new HashSet<>();
        for (String e : evidence) {
            for (String[] t : tokens(e)) {
                bare.add(t[0]);
                if (t[1] != null) {
                    withUnit.add(t[0] + t[1]);
                }
            }
        }
        List<String> mismatches = new ArrayList<>();
        for (String[] t : tokens(answer)) {
            boolean ok = t[1] == null ? bare.contains(t[0]) : withUnit.contains(t[0] + t[1]);
            if (!ok) {
                mismatches.add(t[0] + (t[1] == null ? "" : t[1]));
            }
        }
        return new NumberCheck(mismatches.isEmpty(), List.copyOf(mismatches));
    }

    /** [정규화한 숫자, 정규화한 단위(없으면 null)] 목록. */
    static List<String[]> tokens(String text) {
        List<String[]> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            out.add(new String[] {normalizeNumber(m.group(1)), normalizeUnit(m.group(2))});
        }
        return out;
    }

    static List<String> numbers(String text) {
        return tokens(text).stream().map(t -> t[0]).toList();
    }

    private static String normalizeNumber(String raw) {
        String n = raw.replace(",", "");
        if (n.contains(".")) {
            n = n.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return n.replaceFirst("^0+(?=\\d)", "");
    }

    private static String normalizeUnit(String unit) {
        if (unit == null) {
            return null;
        }
        String u = unit.replace(" ", "");
        return switch (u) {
            case "퍼센트" -> "%";
            case "㎥" -> "m3";
            default -> u;
        };
    }
}
