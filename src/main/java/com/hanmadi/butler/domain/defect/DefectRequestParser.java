package com.hanmadi.butler.domain.defect;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * "욕실 타일이 깨졌어, AS 접수해 줘" 같은 접수 요청에서 하자 종류·위치·긴급 여부를 뽑는다(규칙 기반, LLM 없음).
 * "AS 접수는 어떻게 해?", "도배 하자는 몇 년까지 보수받아?" 같은 질문은 접수 요청이 아니라 문서 질문이다.
 */
@Component
public class DefectRequestParser {

    private static final Pattern REQUEST = Pattern.compile(
            "(접수\\s*해|신청\\s*해|수리\\s*해|고쳐\\s*줘|고쳐\\s*주세요|봐\\s*줘|와\\s*줘|요청\\s*해|접수\\s*부탁|수리\\s*부탁|AS\\s*해|A/S\\s*해)");
    /**
     * 정보를 묻는 질문형(E12): "하자는 어떻게 접수해?", "벽지가 뜨면 무료로 고쳐 줘?"처럼 방법·시기·비용·가능 여부를 묻는 말이
     * 있으면 접수 요청이 아니라 문서 질문이다. "욕실 타일이 깨졌어, AS 접수해 줘" 같은 명시적 요청에는 이런 말이 없다.
     */
    private static final Pattern INFO_QUESTION = Pattern.compile(
            "(어떻게|언제|어디서|어디로|어디에|얼마|몇|무료|유상|비용|기간|절차|방법|되나요|돼\\?|되\\?|있어\\?|있나요|가능|할\\s*수\\s*있)");
    /**
     * 명시적 요청(E12b): 정보 질문이 함께 있어도 접수로 본다. "접수해 줄래?", "신청해 주세요"처럼 접수·신청을 해 달라는 말,
     * 또는 "타일 고쳐 줘", "와 주세요"처럼 물음표 없이 끝나는 수리 요청. "무료로 고쳐 줘?"(물음표)와 "어떻게 접수해?"는 해당하지 않는다.
     */
    private static final Pattern EXPLICIT = Pattern.compile(
            "(접수|신청)\\s*(해\\s*)?(줘|주세요|줄래|줄\\s*수|부탁)|(고쳐|와|수리\\s*해|봐)\\s*(줘|주세요|줄래)(?!\\s*\\?)");
    private static final Pattern URGENT = Pattern.compile("(누수|물이\\s*새|물\\s*새|단전|정전|가스\\s*누출|가스\\s*냄새)");

    private static final Map<String, String> CATEGORY = new LinkedHashMap<>();
    private static final Map<String, String> LOCATION = new LinkedHashMap<>();

    static {
        CATEGORY.put("누수", "누수·방수");
        CATEGORY.put("물이 새", "누수·방수");
        CATEGORY.put("물 새", "누수·방수");
        CATEGORY.put("방수", "누수·방수");
        CATEGORY.put("도배", "도배");
        CATEGORY.put("벽지", "도배");
        CATEGORY.put("타일", "타일");
        CATEGORY.put("창문", "창호");
        CATEGORY.put("창호", "창호");
        CATEGORY.put("샷시", "창호");
        CATEGORY.put("현관문", "문");
        CATEGORY.put("문고리", "문");
        CATEGORY.put("손잡이", "문");
        CATEGORY.put("콘센트", "전기");
        CATEGORY.put("조명", "전기");
        CATEGORY.put("전등", "전기");
        CATEGORY.put("하수구", "배관");
        CATEGORY.put("배수구", "배관");
        CATEGORY.put("막혔", "배관");
        CATEGORY.put("곰팡이", "결로·곰팡이");
        CATEGORY.put("결로", "결로·곰팡이");
        CATEGORY.put("균열", "균열");
        CATEGORY.put("금이", "균열");
        LOCATION.put("욕실", "욕실");
        LOCATION.put("화장실", "욕실");
        LOCATION.put("주방", "주방");
        LOCATION.put("부엌", "주방");
        LOCATION.put("거실", "거실");
        LOCATION.put("안방", "안방");
        LOCATION.put("작은방", "작은방");
        LOCATION.put("베란다", "발코니");
        LOCATION.put("발코니", "발코니");
        LOCATION.put("현관", "현관");
        LOCATION.put("천장", "천장");
    }

    public record Parsed(String category, String location, boolean urgent) {
    }

    public boolean isRequest(String text) {
        return REQUEST.matcher(text).find()
                && (EXPLICIT.matcher(text).find() || !INFO_QUESTION.matcher(text).find())
                && (text.contains("AS") || text.contains("A/S") || text.contains("하자") || text.contains("수리")
                    || CATEGORY.keySet().stream().anyMatch(text::contains)
                    || text.matches(".*(깨졌|부서졌|고장|안\\s*열|안\\s*닫|들떴|떨어졌).*"));
    }

    public Parsed parse(String text) {
        String category = CATEGORY.entrySet().stream().filter(e -> text.contains(e.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse("기타");
        String location = LOCATION.entrySet().stream().filter(e -> text.contains(e.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse(null);
        return new Parsed(category, location, URGENT.matcher(text).find());
    }
}
