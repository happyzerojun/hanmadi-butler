package com.hanmadi.butler.core.assistant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberCheck;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberMatch;

/**
 * 답변 속 숫자가 모두 근거(도구 결과, 인용 문단, 질문, 코드가 만든 초안)에 있는지 검사한다(NFR-03: 도구와 다른 숫자 0).
 * 단위가 붙은 숫자는 단위까지 같아야 한다. 근거에 "9시"만 있을 때 답의 "9일"은 불일치다.
 * 단위가 없는 숫자는 근거의 어떤 숫자와 같으면 통과한다. 쉼표·끝자리 0·"퍼센트"/"%" 표기 차이는 정규화한다.
 * 숫자마다 어느 근거에서 왔는지(출처 라벨)를 함께 돌려준다. 같은 숫자가 여러 근거에 있으면 도구 > 인용 > 질문 > 초안.
 */
@Component
public class NumberGuard {

    private static final Pattern NUMBER = Pattern.compile(
            "(\\d[\\d,]*(?:\\.\\d+)?)\\s*(시간|년|월|일|시|분|%|퍼센트|kWh|m3|㎥|㎡|호기|동|호|만\\s*원|천\\s*원|원|명|세|데시벨|도|대|박|회|층|센티미터)?");

    /** 답에서 뽑은 숫자 하나. surface는 답에 쓰인 그대로. */
    record Token(String number, String unit, String surface) {
        String key() {
            return unit == null ? number : number + unit;
        }
    }

    public NumberCheck check(String answer, List<Evidence> evidence) {
        List<Evidence> ordered = evidence.stream()
                .sorted(Comparator.comparingInt(e -> e.kind().ordinal()))
                .toList();
        List<List<Token>> evTokens = ordered.stream().map(e -> tokens(e.text())).toList();
        List<String> mismatches = new ArrayList<>();
        List<NumberMatch> matches = new ArrayList<>();
        for (Token t : tokens(answer)) {
            String source = null;
            for (int i = 0; i < ordered.size() && source == null; i++) {
                for (Token e : evTokens.get(i)) {
                    boolean same = t.unit() == null ? e.number().equals(t.number()) : e.key().equals(t.key());
                    if (same) {
                        source = ordered.get(i).label();
                        break;
                    }
                }
            }
            if (source == null) {
                mismatches.add(t.key());
            }
            matches.add(new NumberMatch(t.surface(), source != null, source));
        }
        return new NumberCheck(mismatches.isEmpty(), List.copyOf(mismatches), List.copyOf(matches));
    }

    /** 라벨 없는 근거 문자열로 검사한다(테스트·간단한 호출용). */
    public NumberCheck checkTexts(String answer, List<String> evidence) {
        return check(answer, evidence.stream().map(e -> new Evidence(Evidence.Kind.CITATION, "근거", e)).toList());
    }

    static List<Token> tokens(String text) {
        List<Token> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            out.add(new Token(normalizeNumber(m.group(1)), normalizeUnit(m.group(2)), m.group().strip()));
        }
        return out;
    }

    static List<String> numbers(String text) {
        return tokens(text).stream().map(Token::number).toList();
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
