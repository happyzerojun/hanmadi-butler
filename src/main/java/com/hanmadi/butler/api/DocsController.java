package com.hanmadi.butler.api;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.ingest.DocType;
import com.hanmadi.butler.core.ingest.DocumentService;
import com.hanmadi.butler.core.ingest.DocumentService.UpsertResult;
import com.hanmadi.butler.core.ingest.SeedDocumentReader;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 문서 목록과 공지 올리기(FR-03, FR-13). 데모 단지는 1개라 complexId=1. */
@RestController
@RequestMapping("/api/docs")
public class DocsController {

    static final Long COMPLEX_ID = 1L;
    static final String DEMO_NOTICE = "demo/11_공지_주차장도장공사.md";

    private final DocumentService documents;
    private final SeedDocumentReader reader;
    private final SeedProperties seed;

    public DocsController(DocumentService documents, SeedDocumentReader reader, SeedProperties seed) {
        this.documents = documents;
        this.reader = reader;
        this.seed = seed;
    }

    public record DocView(Long id, String docNo, String title, DocType docType, LocalDateTime updatedAt) {
    }

    public record UpsertRequest(String docNo, @NotBlank String title, @NotNull DocType docType,
                                @NotBlank String body) {
    }

    @GetMapping
    public List<DocView> list() {
        return documents.list(COMPLEX_ID).stream()
                .map(d -> new DocView(d.getId(), d.getDocNo(), d.getTitle(), d.getDocType(), d.getUpdatedAt()))
                .toList();
    }

    @PostMapping
    public UpsertResult upsert(@Valid @RequestBody UpsertRequest req) {
        return documents.upsert(COMPLEX_ID, req.docNo(), req.title(), req.docType(), req.body());
    }

    /** 시연용 11번 공지 본문(관리자 화면 "예시 불러오기"). 저장하지 않는다. */
    @GetMapping("/demo-notice")
    public UpsertRequest demoNotice() {
        var d = reader.read(seed.dir().resolve(Path.of(DEMO_NOTICE)));
        return new UpsertRequest(null, d.title(), d.docType(), d.body());
    }
}
