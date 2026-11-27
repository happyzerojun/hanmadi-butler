package com.hanmadi.butler.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.ingest.IndexingService;
import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.domain.complex.ComplexRepository;

/** 기동 시 시드 적재. 기본값 IF_EMPTY: 단지가 없을 때만 적재한다. */
@Component
@Order(10)
public class SeedOnStartup implements ApplicationRunner {

    private final SeedProperties seed;
    private final DemoResetService reset;
    private final IndexingService indexing;
    private final ComplexRepository complexes;
    private final LlmGateway llm;

    public SeedOnStartup(SeedProperties seed, DemoResetService reset, IndexingService indexing,
                         ComplexRepository complexes, LlmGateway llm) {
        this.llm = llm;
        this.seed = seed;
        this.reset = reset;
        this.indexing = indexing;
        this.complexes = complexes;
    }

    @Override
    public void run(ApplicationArguments args) {
        switch (seed.onStartup()) {
            case ALWAYS -> reset.reset();
            case IF_EMPTY -> {
                if (reset.isEmpty()) {
                    reset.reset();
                }
            }
            case NEVER -> {
            }
        }
        // BM25 인덱스는 메모리에만 있으므로 기동할 때마다 DB 청크로 다시 만든다.
        complexes.findAll().forEach(c -> indexing.rebuildIndexes(c.getId()));
        // 저장소에 커밋된 LLM 녹화본(seed/recordings)을 읽어 replay에 쓴다.
        llm.importRecordings();
    }
}
