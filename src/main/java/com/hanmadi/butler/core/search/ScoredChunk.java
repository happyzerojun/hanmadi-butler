package com.hanmadi.butler.core.search;

/** 검색 결과 한 건. score의 척도는 검색 방식마다 다르다(BM25 점수, 코사인 유사도, RRF 점수). */
public record ScoredChunk(Long chunkId, Long docId, String docNo, String docTitle, String section, String text,
                          int ordinal, double score) {
}
