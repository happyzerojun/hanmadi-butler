package com.hanmadi.butler.core.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 질문 유형 → 답 유형 재정렬(실험 E6, 검증 세트 D9로 조정).
 * "어디로 연락해?", "누구한테 문의해?"처럼 연락처를 묻는 질문이면, 상위 후보 중 연락 정보가 든 문단을 앞으로 올린다.
 * 연락 정보 점수 = 내선·전화 번호 표기 + "연락/문의/당직/신고" 같은 연락 동사의 개수. 같은 점수면 원래 순위를 지킨다.
 * 단어가 같아도 뜻이 다른 문단(예: 09 에너지 절감 안내의 "누수를 의심해야 한다")이 위로 오는 문제를 푼다.
 */
@Component
public class QuestionTypeReranker {

    static final int WINDOW = 5;
    static final Pattern CONTACT_QUESTION = Pattern.compile(
            "(어디(로|에|에다)?\\s*(연락|문의|신고|전화)|누구(한테|에게)\\s*(연락|문의|말해|신고)|연락처|전화\\s*번호|어디에\\s*말해)");
    private static final Pattern NUMBER_INFO = Pattern.compile("(내선\\s*\\d+|\\d{2,4}-\\d{3,4}-\\d{4})");
    private static final Pattern CONTACT_WORD = Pattern.compile("(연락|문의|당직|신고)");

    private final boolean enabled;

    public QuestionTypeReranker(@Value("${app.search.contact-rerank:true}") boolean enabled) {
        this.enabled = enabled;
    }

    public List<ScoredChunk> rerank(String question, List<ScoredChunk> ranked) {
        if (!enabled || ranked.size() < 2 || !CONTACT_QUESTION.matcher(question).find()) {
            return ranked;
        }
        int n = Math.min(WINDOW, ranked.size());
        List<int[]> order = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            order.add(new int[] {i, contactScore(ranked.get(i).text())});
        }
        order.sort(Comparator.<int[]>comparingInt(a -> -a[1]).thenComparingInt(a -> a[0]));
        List<ScoredChunk> out = new ArrayList<>(ranked.size());
        for (int[] o : order) {
            out.add(ranked.get(o[0]));
        }
        out.addAll(ranked.subList(n, ranked.size()));
        return out;
    }

    static int contactScore(String text) {
        int score = 0;
        Matcher n = NUMBER_INFO.matcher(text);
        if (n.find()) {
            score++;
        }
        Matcher w = CONTACT_WORD.matcher(text);
        while (w.find()) {
            score++;
        }
        return score;
    }
}
