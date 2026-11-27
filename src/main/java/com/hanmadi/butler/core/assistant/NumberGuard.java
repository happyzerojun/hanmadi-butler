package com.hanmadi.butler.core.assistant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.assistant.AssistantModels.Evidence;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberCheck;
import com.hanmadi.butler.core.assistant.AssistantModels.NumberMatch;

/**
 * 답변 속 숫자가 모두 근거(도구 결과, 인용 문단, 질문, 코드가 만든 초안)에 있는지 검사한다(NFR-03: 도구와 다른 숫자 0).
 * 단위가 붙은 숫자는 단위까지 같아야 한다. 근거에 "9시"만 있을 때 답의 "9일"은 불일치다.
 * 단위가 없는 숫자는 근거의 어떤 숫자와 같으면 통과한다. 쉼표·끝자리 0·"퍼센트"/"%" 표기 차이는 정규화한다.
 * 숫자마다 어느 근거에서 왔는지(출처 라벨)를 함께 돌려준다. 같은 숫자가 여러 근거에 있으면 도구 > 인용 > 질문 > 초안.
 * 숫자 밖의 사실도 본다(작업 5): 요일("수요일", "(토)"), 시설 이름(seed/assistant/facility_terms.txt),
 * 동·호기("102동", "1·2호기")도 근거에 없으면 불일치다. 동·호·호기는 단위 붙은 숫자로 검사한다.
 */
@Component
public class NumberGuard {

    private static final Pattern NUMBER = Pattern.compile(
            "(\\d[\\d,]*(?:\\.\\d+)?)\\s*(시간|년|월|일|시|분|%|퍼센트|kWh|m3|㎥|㎡|호기|동|호|만\\s*원|천\\s*원|원|명|세|데시벨|도|대|박|회|층|센티미터)?");

    /** "1·2호기", "101, 102동"처럼 나열한 번호. 각각 단위를 붙여 따로 검사한다. */
    private static final Pattern LISTED = Pattern.compile("(\\d+(?:\\s*[·,]\\s*\\d+)+)\\s*(호기|동|호)");
    /** "14:00" 같은 시각은 한 덩어리로 본다(14·00으로 쪼개지 않게). */
    private static final Pattern CLOCK = Pattern.compile("(?<![\\d:])(\\d{1,2}):(\\d{2})(?::\\d{2})?(?![\\d:])");
    private static final Pattern WEEKDAY = Pattern.compile("([월화수목금토일])요일|\\(([월화수목금토일])\\)");

    /** 답에서 뽑은 숫자 하나. surface는 답에 쓰인 그대로. */
    record Token(String number, String unit, String surface, int start) {
        String key() {
            return unit == null ? number : number + unit;
        }
    }

    /** 숫자 밖의 사실 하나. alternatives 중 하나라도 근거에 있으면 통과. */
    private record Fact(int start, String surface, String kind, List<String> alternatives) {
    }

    private final List<List<String>> facilities;

    /** 시설 검사 없이 숫자·요일·동호기만 본다(단위 테스트용). */
    public NumberGuard() {
        this(List.of());
    }

    public NumberGuard(List<List<String>> facilityGroups) {
        this.facilities = facilityGroups.stream().map(List::copyOf).toList();
    }

    @Autowired
    public NumberGuard(SeedProperties seed) {
        this(readFacilities(seed));
    }

    private static List<List<String>> readFacilities(SeedProperties seed) {
        var file = seed.dir().resolve("assistant/facility_terms.txt");
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .map(String::strip)
                    .filter(l -> !l.isEmpty() && !l.startsWith("#"))
                    .map(l -> Arrays.stream(l.split(",")).map(String::strip).filter(w -> !w.isEmpty()).toList())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("시설 이름 목록을 읽지 못했다: " + file, e);
        }
    }

    public NumberCheck check(String answer, List<Evidence> evidence) {
        List<Evidence> ordered = evidence.stream()
                .sorted(Comparator.comparingInt(e -> e.kind().ordinal()))
                .toList();
        List<List<Token>> evTokens = ordered.stream().map(e -> tokens(e.text())).toList();
        record Found(int start, String failKey, NumberMatch match) {
        }
        List<Found> found = new ArrayList<>();
        // 같은 숫자가 답에 두 번 나오면(예: 전월 240kWh, 평균 240kWh) 같은 우선순위 안에서 그 숫자에 아직 덜 쓴 근거를 고른다.
        // (근거별·숫자별로 센다. 근거 전체 사용 횟수로 세면 "10시"가 다른 문서의 "오후 10시"로 잘못 붙는다)
        java.util.Map<String, Integer> used = new java.util.HashMap<>();
        for (Token t : tokens(answer)) {
            String source = null;
            int best = -1;
            for (int i = 0; i < ordered.size(); i++) {
                if (best >= 0 && ordered.get(i).kind() != ordered.get(best).kind()) {
                    break;
                }
                for (Token e : evTokens.get(i)) {
                    boolean same = t.unit() == null ? e.number().equals(t.number()) : e.key().equals(t.key());
                    if (same) {
                        if (best < 0 || used.getOrDefault(i + "|" + t.key(), 0) < used.getOrDefault(best + "|" + t.key(), 0)) {
                            best = i;
                        }
                        break;
                    }
                }
            }
            if (best >= 0) {
                used.merge(best + "|" + t.key(), 1, Integer::sum);
                source = ordered.get(best).label();
            }
            found.add(new Found(t.start(), t.key(), new NumberMatch(t.surface(), source != null, source)));
        }
        for (Fact f : facts(answer)) {
            String source = null;
            for (Evidence e : ordered) {
                String text = e.text() == null ? "" : e.text();
                if (f.alternatives().stream().anyMatch(text::contains)) {
                    source = e.label();
                    break;
                }
            }
            found.add(new Found(f.start(), f.surface(), new NumberMatch(f.surface(), source != null, source, f.kind())));
        }
        // 화면이 답에 나온 순서대로 밑줄을 긋도록 위치순으로 정렬한다.
        List<Found> sorted = new ArrayList<>(found);
        sorted.sort(Comparator.comparingInt(Found::start));
        List<String> mismatches = sorted.stream().filter(x -> !x.match().ok()).map(Found::failKey).toList();
        List<NumberMatch> matches = sorted.stream().map(Found::match).toList();
        return new NumberCheck(mismatches.isEmpty(), List.copyOf(mismatches), List.copyOf(matches));
    }

    /** 요일과 시설 이름. 시설은 긴 이름부터 찾아 "지하주차장" 안의 "주차장"을 따로 세지 않는다. */
    private List<Fact> facts(String answer) {
        List<Fact> out = new ArrayList<>();
        if (answer == null) {
            return out;
        }
        Matcher w = WEEKDAY.matcher(answer);
        while (w.find()) {
            String d = w.group(1) != null ? w.group(1) : w.group(2);
            out.add(new Fact(w.start(), w.group(), "요일", List.of(d + "요일", "(" + d + ")")));
        }
        boolean[] taken = new boolean[answer.length()];
        List<String[]> names = new ArrayList<>();
        for (List<String> g : facilities) {
            for (String n : g) {
                names.add(new String[] {n, String.join("\u0000", g)});
            }
        }
        names.sort(Comparator.comparingInt((String[] n) -> n[0].length()).reversed());
        for (String[] n : names) {
            int from = 0;
            int i;
            while ((i = answer.indexOf(n[0], from)) >= 0) {
                from = i + n[0].length();
                boolean free = true;
                for (int k = i; k < from; k++) {
                    free &= !taken[k];
                }
                if (!free) {
                    continue;
                }
                for (int k = i; k < from; k++) {
                    taken[k] = true;
                }
                out.add(new Fact(i, n[0], "시설", List.of(n[1].split("\u0000"))));
            }
        }
        return out;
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
        Matcher l = LISTED.matcher(text);
        Set<Integer> listedStarts = new LinkedHashSet<>();
        List<Token> listed = new ArrayList<>();
        while (l.find()) {
            String unit = normalizeUnit(l.group(2));
            for (String n : l.group(1).split("\\s*[·,]\\s*")) {
                listed.add(new Token(normalizeNumber(n), unit, n.strip() + l.group(2), l.start()));
            }
            for (int k = l.start(); k < l.end(); k++) {
                listedStarts.add(k);
            }
        }
        Matcher clock = CLOCK.matcher(text);
        Set<Integer> clockPos = new LinkedHashSet<>();
        while (clock.find()) {
            String hm = Integer.parseInt(clock.group(1)) + ":" + clock.group(2);
            out.add(new Token(hm, "시각", clock.group(1) + ":" + clock.group(2), clock.start()));
            for (int k = clock.start(); k < clock.end(); k++) {
                clockPos.add(k);
            }
        }
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            if (listedStarts.contains(m.start()) || clockPos.contains(m.start())) {
                continue;
            }
            out.add(new Token(normalizeNumber(m.group(1)), normalizeUnit(m.group(2)), m.group().strip(), m.start()));
        }
        out.addAll(listed);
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
