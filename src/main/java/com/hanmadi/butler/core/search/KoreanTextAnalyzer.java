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

    public KoreanTextAnalyzer(SeedProperties seed) {
        UserDictionary dict;
        try (Reader r = Files.newBufferedReader(seed.userDictionary(), StandardCharsets.UTF_8)) {
            dict = UserDictionary.open(r);
        } catch (IOException e) {
            throw new UncheckedIOException("Nori 사용자 사전을 읽지 못했다: " + seed.userDictionary(), e);
        }
        this.analyzer = new KoreanAnalyzer(dict, DecompoundMode.MIXED,
                KoreanPartOfSpeechStopFilter.DEFAULT_STOP_TAGS, false);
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
    }
}
