package com.hanmadi.butler.core.ingest;

import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 문서 청크. 출처 표시 단위이자 BM25·벡터 검색 단위다.
 * 한국어 BM25는 DB가 아니라 앱의 Lucene+Nori 인덱스에서 계산한다.
 */
@Entity
@Table(name = "doc_chunk")
public class DocChunk {

    public static final int EMBEDDING_DIM = 384;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doc_id", nullable = false)
    private Doc doc;

    @Column(nullable = false)
    private int ordinal;

    @Column(length = 200)
    private String section;

    @Column(nullable = false, columnDefinition = "text")
    private String text;

    @Column(name = "chunk_hash", nullable = false, length = 64)
    private String chunkHash;

    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = EMBEDDING_DIM)
    @Column(name = "embedding")
    private float[] embedding;

    protected DocChunk() {
    }

    public DocChunk(Doc doc, int ordinal, String section, String text, String chunkHash) {
        this.doc = doc;
        this.ordinal = ordinal;
        this.section = section;
        this.text = text;
        this.chunkHash = chunkHash;
    }

    public void attachEmbedding(float[] embedding) {
        if (embedding.length != EMBEDDING_DIM) {
            throw new IllegalArgumentException("임베딩 차원이 " + EMBEDDING_DIM + "이 아니다: " + embedding.length);
        }
        this.embedding = embedding;
    }

    public void moveTo(int ordinal) {
        this.ordinal = ordinal;
    }

    public Long getId() { return id; }
    public Doc getDoc() { return doc; }
    public int getOrdinal() { return ordinal; }
    public String getSection() { return section; }
    public String getText() { return text; }
    public String getChunkHash() { return chunkHash; }
    public float[] getEmbedding() { return embedding; }
}
