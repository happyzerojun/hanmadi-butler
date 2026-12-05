package com.hanmadi.butler.core.ingest;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DocChunkRepository extends JpaRepository<DocChunk, Long> {

    /** 처리기가 트랜잭션 밖에서 문서 번호·제목을 읽으므로 doc을 함께 가져온다. */
    @EntityGraph(attributePaths = "doc")
    List<DocChunk> findByDocOrderByOrdinal(Doc doc);

    @Query("select c from DocChunk c join fetch c.doc d where d.complexId = :complexId order by d.docNo, c.ordinal")
    List<DocChunk> findAllWithDoc(Long complexId);

    @Query("select c from DocChunk c join fetch c.doc d where d.id = :docId order by c.ordinal")
    List<DocChunk> findByDocIdWithDoc(Long docId);
}
