package com.hanmadi.butler.core.ingest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.hanmadi.butler.common.Hashes;
import com.hanmadi.butler.core.ingest.ChunkIndexListener.IndexedChunk;
import com.hanmadi.butler.core.search.E5Embedder;

/**
 * 문서를 청크로 나눠 저장하고 검색 인덱스에 반영한다.
 * 증분 색인(FR-03): chunk_hash가 같은 청크는 그대로 두고, 새 청크만 추가하고, 사라진 청크만 지운다.
 */
@Service
public class IndexingService {

    private final MarkdownChunker chunker;
    private final DocChunkRepository chunks;
    private final List<ChunkIndexListener> listeners;
    private final E5Embedder embedder;

    public IndexingService(MarkdownChunker chunker, DocChunkRepository chunks, List<ChunkIndexListener> listeners,
                           E5Embedder embedder) {
        this.chunker = chunker;
        this.chunks = chunks;
        this.listeners = listeners;
        this.embedder = embedder;
    }

    /** 임베딩에 넣는 텍스트: 문서 제목과 섹션을 앞에 붙여 짧은 청크도 맥락을 갖게 한다. */
    static String embeddingText(Doc doc, String section, String text) {
        return doc.getTitle() + (section == null ? "" : " > " + section) + "\n" + text;
    }

    public record Result(int added, int skipped, int removed) {
    }

    @Transactional
    public Result index(Doc doc) {
        List<MarkdownChunker.Chunk> fresh = chunker.chunk(doc.getBody());
        Map<String, DocChunk> existing = new HashMap<>();
        for (DocChunk c : chunks.findByDocOrderByOrdinal(doc)) {
            existing.put(c.getChunkHash(), c);
        }
        Set<String> keep = new HashSet<>();
        int added = 0;
        int skipped = 0;
        for (MarkdownChunker.Chunk c : fresh) {
            String hash = Hashes.sha256((c.section() == null ? "" : c.section()) + "\n" + c.text());
            if (!keep.add(hash)) {
                continue; // 같은 문서 안의 완전히 같은 청크는 한 번만
            }
            DocChunk old = existing.get(hash);
            if (old != null) {
                old.moveTo(c.ordinal());
                skipped++;
            } else {
                DocChunk created = new DocChunk(doc, c.ordinal(), c.section(), c.text(), hash);
                if (embedder.available()) {
                    created.attachEmbedding(
                            embedder.embedPassages(List.of(embeddingText(doc, c.section(), c.text())))[0]);
                }
                chunks.save(created);
                added++;
            }
        }
        int removed = 0;
        for (DocChunk old : existing.values()) {
            if (!keep.contains(old.getChunkHash())) {
                chunks.delete(old);
                removed++;
            }
        }
        chunks.flush();
        List<IndexedChunk> snapshot = chunks.findByDocIdWithDoc(doc.getId()).stream().map(IndexedChunk::of).toList();
        Long docId = doc.getId();
        afterCommit(() -> listeners.forEach(l -> l.replaceDocument(docId, snapshot)));
        return new Result(added, skipped, removed);
    }

    /** DB의 청크로 검색 인덱스를 다시 만든다(기동 시, 데모 초기화 후). */
    @Transactional(readOnly = true)
    public int rebuildIndexes(Long complexId) {
        List<IndexedChunk> all = chunks.findAllWithDoc(complexId).stream().map(IndexedChunk::of).toList();
        afterCommit(() -> listeners.forEach(l -> l.rebuild(all)));
        return all.size();
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
