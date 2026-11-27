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
 * 답변 속 숫자가 모두 근거(도구 결과, 인용 문단, 질문)에 있는지 검사한다(NFR-03: 도구와 다른 숫자 0).
 * 숫자는 쉼표를 빼고 정규화해 비교한다("1,000" = "1000", "42.0" = "42").
 */
@Component
public class NumberGuard {

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");

    public NumberCheck check(String answer, List<String> evidence) {
        Set<String> allowed = new HashSet<>();
        for (String e : evidence) {
            allowed.addAll(numbers(e));
        }
        List<String> mismatches = new ArrayList<>();
        for (String n : numbers(answer)) {
            if (!allowed.contains(n)) {
                mismatches.add(n);
            }
        }
        return new NumberCheck(mismatches.isEmpty(), List.copyOf(mismatches));
    }

    static List<String> numbers(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            String n = m.group().replace(",", "");
            if (n.contains(".")) {
                n = n.replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            n = n.replaceFirst("^0+(?=\\d)", "");
            out.add(n);
        }
        return out;
    }
}
