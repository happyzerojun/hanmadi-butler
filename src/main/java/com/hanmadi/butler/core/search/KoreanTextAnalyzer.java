package com.hanmadi.butler.core.search;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.ko.KoreanAnalyzer;
import org.apache.lucene.analysis.ko.KoreanPartOfSpeechStopFilter;
import org.apache.lucene.analysis.ko.KoreanTokenizer.DecompoundMode;
import org.apache.lucene.analysis.ko.dict.UserDictionary;
import org.apache.lucene.analysis.ko.tokenattributes.PartOfSpeechAttribute;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;

import jakarta.annotation.PreDestroy;

/**
 * Nori 형태소 분석기. 색인과 질의, 형광펜 줄 고르기, 핵심어 추출이 모두 같은 분석기를 쓴다.
 * 복합명사는 MIXED(원형과 분해형 둘 다)로 색인해 "층간소음"과 "소음" 모두 찾게 한다.
 */
@Component
public class KoreanTextAnalyzer {

    private final Analyzer analyzer;
    /** 핵심어 추출용: 복합명사를 나누지 않는다("층간소음"을 한 단어로). */
    private final Analyzer nounAnalyzer;

    public KoreanTextAnalyzer(SeedProperties seed, ColloquialProps colloquial) {
        UserDictionary dict;
        try {
            String text = Files.readString(seed.userDictionary(), StandardCharsets.UTF_8);
            if (colloquial != null && colloquial.userdict()) {
                // E9b: 구어·줄임말 추가분(이삿날, 엘베 등)을 같은 사전에 더한다.
                text = text + "\n" + Files.readString(seed.colloquialUserDictionary(), StandardCharsets.UTF_8);
            }
            try (Reader r = new java.io.StringReader(text)) {
                dict = UserDictionary.open(r);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Nori 사용자 사전을 읽지 못했다: " + seed.userDictionary(), e);
        }
        this.analyzer = new KoreanAnalyzer(dict, DecompoundMode.MIXED,
                KoreanPartOfSpeechStopFilter.DEFAULT_STOP_TAGS, false);
        this.nounAnalyzer = new KoreanAnalyzer(dict, DecompoundMode.NONE,
                KoreanPartOfSpeechStopFilter.DEFAULT_STOP_TAGS, false);
    }

    /** 명사(일반·고유)와 외국어 토큰만 뽑는다. 숫자는 뺀다. */
    public List<String> nouns(String text) {
        List<String> out = new ArrayList<>();
        try (TokenStream ts = nounAnalyzer.tokenStream("body", text)) {
            CharTermAttribute term = ts.addAttribute(CharTermAttribute.class);
            PartOfSpeechAttribute pos = ts.addAttribute(PartOfSpeechAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                var tag = pos.getLeftPOS();
                if (tag == null) {
                    continue;
                }
                String t = tag.name();
                if (t.equals("NNG") || t.equals("NNP") || t.equals("SL")) {
                    out.add(term.toString().toLowerCase());
                }
            }
            ts.end();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    public Analyzer analyzer() {
        return analyzer;
    }

    /** 텍스트를 검색 토큰 목록으로 바꾼다(조사·어미 등은 빠진다). */
    public List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        try (TokenStream ts = analyzer.tokenStream("body", text)) {
            CharTermAttribute term = ts.addAttribute(CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                out.add(term.toString());
            }
            ts.end();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    @PreDestroy
    void close() {
        analyzer.close();
        nounAnalyzer.close();
    }
}
