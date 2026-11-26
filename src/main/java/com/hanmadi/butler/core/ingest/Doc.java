package com.hanmadi.butler.core.ingest;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 검색 대상 문서. core 패키지는 도메인을 모르도록 단지는 id 값으로만 참조한다(설계 3장).
 * docNo는 시드 파일 번호('01'~'11')이며 평가 정답 표기와 같다.
 */
@Entity
@Table(name = "doc")
public class Doc {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "complex_id", nullable = false)
    private Long complexId;

    @Column(name = "doc_no", nullable = false, length = 10)
    private String docNo;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false, length = 10)
    private DocType docType;

    @Column(nullable = false, columnDefinition = "text")
    private String body;

    /** 본문 SHA-256. 같으면 재색인하지 않는다. */
    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "source_path", length = 300)
    private String sourcePath;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Doc() {
    }

    public Doc(Long complexId, String docNo, String title, DocType docType, String body, String contentHash,
               String sourcePath, LocalDateTime updatedAt) {
        this.complexId = complexId;
        this.docNo = docNo;
        this.title = title;
        this.docType = docType;
        this.body = body;
        this.contentHash = contentHash;
        this.sourcePath = sourcePath;
        this.updatedAt = updatedAt;
    }

    /** 본문이 바뀌었으면 true를 돌려준다(증분 색인 판단). */
    public boolean updateBody(String title, String body, String contentHash, LocalDateTime now) {
        if (this.contentHash.equals(contentHash) && this.title.equals(title)) {
            return false;
        }
        this.title = title;
        this.body = body;
        this.contentHash = contentHash;
        this.updatedAt = now;
        return true;
    }

    public Long getId() { return id; }
    public Long getComplexId() { return complexId; }
    public String getDocNo() { return docNo; }
    public String getTitle() { return title; }
    public DocType getDocType() { return docType; }
    public String getBody() { return body; }
    public String getContentHash() { return contentHash; }
    public String getSourcePath() { return sourcePath; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
