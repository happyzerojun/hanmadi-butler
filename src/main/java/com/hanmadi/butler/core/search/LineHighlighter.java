package com.hanmadi.butler.core.search;

import java.util.List;

import org.springframework.stereotype.Component;

/**
 * 근거 청크에서 형광펜을 칠할 줄을 고른다(결정 Q1). 질문 핵심어(동의어 포함)가 가장 많이 들어 있는 줄,
 * 같으면 앞줄. LLM을 쓰지 않으므로 항상 같은 줄이 나온다.
 */
@Component
public class LineHighlighter {

    private final AnswerabilityGate gate;
    private final SynonymDictionary synonyms;

    public LineHighlighter(AnswerabilityGate gate, SynonymDictionary synonyms) {
        this.gate = gate;
        this.synonyms = synonyms;
    }

    /** @return 형광펜 줄 번호(0부터). 겹치는 단어가 하나도 없으면 -1 */
    public int bestLine(String query, String chunkText) {
        List<String> terms = gate.coreTerms(query);
        List<String> lines = chunkText.lines().toList();
        int best = -1;
        int bestScore = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).toLowerCase();
            int score = 0;
            for (String t : terms) {
                if (line.contains(t) || synonyms.rawSynonyms(t).stream().anyMatch(line::contains)) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }
}
