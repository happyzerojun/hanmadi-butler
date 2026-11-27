package com.hanmadi.butler.core.ingest;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hanmadi.butler.common.Hashes;

/**
 * 공지 올리기·수정 후 증분 색인(FR-03, FR-13). 같은 번호의 문서가 있으면 본문만 바꾸고, 바뀐 청크만 다시 색인한다.
 */
@Service
public class DocumentService {

    private final DocRepository docs;
    private final IndexingService indexing;
    private final Clock clock;

    public DocumentService(DocRepository docs, IndexingService indexing, Clock clock) {
        this.docs = docs;
        this.indexing = indexing;
        this.clock = clock;
    }

    public record UpsertResult(Long docId, String docNo, int chunksAdded, int chunksSkipped, int chunksRemoved,
                               long elapsedMs) {
    }

    @Transactional
    public UpsertResult upsert(Long complexId, String docNo, String title, DocType type, String body) {
        long t0 = System.nanoTime();
        LocalDateTime now = LocalDateTime.now(clock);
        String no = docNo != null ? docNo : nextDocNo(complexId);
        String normalized = body.replace("\r\n", "\n");
        String hash = Hashes.sha256(normalized);
        Doc doc = docs.findByComplexIdAndDocNo(complexId, no).orElse(null);
        if (doc == null) {
            doc = docs.save(new Doc(complexId, no, title, type, normalized, hash, null, now));
        } else {
            doc.updateBody(title, normalized, hash, now);
        }
        var r = indexing.index(doc);
        return new UpsertResult(doc.getId(), no, r.added(), r.skipped(), r.removed(),
                (System.nanoTime() - t0) / 1_000_000);
    }

    @Transactional(readOnly = true)
    public List<Doc> list(Long complexId) {
        return docs.findByComplexIdOrderByDocNo(complexId);
    }

    private String nextDocNo(Long complexId) {
        int max = docs.findByComplexIdOrderByDocNo(complexId).stream()
                .mapToInt(d -> d.getDocNo().matches("\\d+") ? Integer.parseInt(d.getDocNo()) : 0).max().orElse(0);
        return String.format("%02d", max + 1);
    }
}
