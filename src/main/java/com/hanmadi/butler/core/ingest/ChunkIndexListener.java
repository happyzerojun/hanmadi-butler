package com.hanmadi.butler.core.ingest;

import java.util.List;

/**
 * 청크가 바뀌었을 때 검색 인덱스(BM25 메모리 인덱스 등)를 갱신하는 쪽이 구현한다.
 * DB 트랜잭션이 커밋된 뒤에 호출된다.
 */
public interface ChunkIndexListener {

    /** 한 문서의 청크 전체를 교체한다. chunks가 비어 있으면 문서를 인덱스에서 지운다. */
    void replaceDocument(Long docId, List<IndexedChunk> chunks);

    /** 인덱스를 비우고 주어진 청크로 다시 만든다. */
    void rebuild(List<IndexedChunk> chunks);

    /** 인덱스에 넣을 청크 스냅샷(엔티티와 분리해 트랜잭션 밖에서 안전하게 쓴다). */
    record IndexedChunk(Long chunkId, Long docId, String docNo, String docTitle, String section, String text,
                        int ordinal) {

        public static IndexedChunk of(DocChunk c) {
            Doc d = c.getDoc();
            return new IndexedChunk(c.getId(), d.getId(), d.getDocNo(), d.getTitle(), c.getSection(), c.getText(),
                    c.getOrdinal());
        }
    }
}
