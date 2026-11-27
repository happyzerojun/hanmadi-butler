package com.hanmadi.butler.core.search;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.ingest.ChunkIndexListener;

/**
 * 단지 문서 전체 텍스트(소문자). 근거 판정에서 "이 말이 단지 문서 어디에라도 나오는가"를 볼 때 쓴다(실험 E7).
 * BM25 인덱스와 같은 경로(청크 색인 이벤트)로 갱신되므로 새 공지도 바로 반영된다.
 */
@Component
public class CorpusText implements ChunkIndexListener {

    private final Map<Long, String> byDoc = new ConcurrentHashMap<>();
    private volatile String all = "";

    @Override
    public synchronized void replaceDocument(Long docId, List<IndexedChunk> chunks) {
        if (chunks.isEmpty()) {
            byDoc.remove(docId);
        } else {
            byDoc.put(docId, join(chunks));
        }
        all = String.join("\n", byDoc.values());
    }

    @Override
    public synchronized void rebuild(List<IndexedChunk> chunks) {
        byDoc.clear();
        chunks.stream().collect(Collectors.groupingBy(IndexedChunk::docId))
                .forEach((docId, list) -> byDoc.put(docId, join(list)));
        all = String.join("\n", byDoc.values());
    }

    /** 문서별 텍스트(소문자). DOCUMENT 범위 판정에 쓴다. */
    public java.util.Collection<String> documents() {
        return List.copyOf(byDoc.values());
    }

    /** 모든 문단의 줄 단위 텍스트(소문자, 문서 제목·섹션 포함). LINE 범위 판정에 쓴다. */
    public List<String> lines() {
        return byDoc.values().stream().flatMap(d -> d.lines())
                .filter(l -> !l.isBlank()).toList();
    }

    /** 한 문서의 텍스트(소문자). 없으면 빈 문자열. */
    public String document(Long docId) {
        return byDoc.getOrDefault(docId, "");
    }

    public boolean contains(String term) {
        return all.contains(term);
    }

    private static String join(List<IndexedChunk> chunks) {
        return chunks.stream()
                .flatMap(c -> c.text().lines().map(l -> c.docTitle() + " " + (c.section() == null ? "" : c.section()) + " " + l))
                .collect(Collectors.joining("\n"))
                .toLowerCase();
    }
}
