package com.hanmadi.butler.demo;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hanmadi.butler.common.Hashes;
import com.hanmadi.butler.common.SeedProperties;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.eval.EvalQuestionParser;
import com.hanmadi.butler.core.eval.EvalQuestionRepository;
import com.hanmadi.butler.core.ingest.Doc;
import com.hanmadi.butler.core.ingest.DocRepository;
import com.hanmadi.butler.core.ingest.IndexingService;
import com.hanmadi.butler.core.ingest.SeedDocumentReader;
import com.hanmadi.butler.domain.complex.ComplexSeedLoader;
import com.hanmadi.butler.domain.energy.EnergyCsvLoader;

import jakarta.persistence.EntityManager;

/**
 * 시드 초기화(FR-12). 예약·채팅·평가 결과를 지우고 시드를 다시 적재해 영상 녹화 시작 상태로 되돌린다.
 * LLM 녹화본(llm_recording)은 지우지 않는다. 지운 뒤 id가 1부터 다시 시작하므로 데모 세대는 항상 id=1이다.
 */
@Service
public class DemoResetService {

    private static final Logger log = LoggerFactory.getLogger(DemoResetService.class);

    /** llm_recording을 뺀 모든 테이블. */
    private static final List<String> TABLES = List.of(
            "eval_result", "eval_run", "eval_question",
            "tool_call_log", "chat_message", "chat_session",
            "doc_chunk", "doc",
            "energy_usage", "energy_peer_avg",
            "defect_report", "reservation", "facility_seat", "facility",
            "household", "complex");

    private final EntityManager em;
    private final Clock clock;
    private final SeedProperties seed;
    private final ComplexSeedLoader complexLoader;
    private final EnergyCsvLoader energyLoader;
    private final SeedDocumentReader docReader;
    private final DocRepository docs;
    private final EvalQuestionParser evalParser;
    private final EvalQuestionRepository evalQuestions;
    private final IndexingService indexing;

    public DemoResetService(EntityManager em, Clock clock, SeedProperties seed, ComplexSeedLoader complexLoader,
                            EnergyCsvLoader energyLoader, SeedDocumentReader docReader, DocRepository docs,
                            EvalQuestionParser evalParser, EvalQuestionRepository evalQuestions,
                            IndexingService indexing) {
        this.em = em;
        this.clock = clock;
        this.seed = seed;
        this.complexLoader = complexLoader;
        this.energyLoader = energyLoader;
        this.docReader = docReader;
        this.docs = docs;
        this.evalParser = evalParser;
        this.evalQuestions = evalQuestions;
        this.indexing = indexing;
    }

    public record Summary(long complexId, long householdId, int documents, int energyMonths, int testQuestions,
                          int devQuestions, int dev2Questions, int dev3Questions,
                          int holdoutQuestions) {
    }

    @Transactional
    public Summary reset() {
        em.createNativeQuery("TRUNCATE " + String.join(", ", TABLES) + " RESTART IDENTITY CASCADE").executeUpdate();
        em.createNativeQuery("ALTER SEQUENCE defect_receipt_seq RESTART WITH 1").executeUpdate();
        em.clear();

        LocalDateTime now = LocalDateTime.now(clock);
        var loaded = complexLoader.load(seed.complexFile());
        Long complexId = loaded.complex().getId();

        var seedDocs = docReader.readAll(seed.docsDir());
        for (var d : seedDocs) {
            Doc doc = docs.save(new Doc(complexId, d.docNo(), d.title(), d.docType(), d.body(),
                    Hashes.sha256(d.body()), d.sourcePath(), now));
            indexing.index(doc);
        }
        indexing.rebuildIndexes(complexId);

        int months = energyLoader.load(seed.energyCsv(), loaded.demoHousehold());

        var test = evalQuestions.saveAll(evalParser.parse(seed.testQuestions(), Split.TEST));
        var dev = evalQuestions.saveAll(evalParser.parse(seed.devQuestions(), Split.DEV));
        int dev2 = java.nio.file.Files.exists(seed.dev2Questions())
                ? evalQuestions.saveAll(evalParser.parse(seed.dev2Questions(), Split.DEV2)).size() : 0;
        int dev3 = java.nio.file.Files.exists(seed.dev3Questions())
                ? evalQuestions.saveAll(evalParser.parse(seed.dev3Questions(), Split.DEV3)).size() : 0;
        // 블라인드 세트: 사람이 쓴 파일이 있으면 적재만 한다(내용은 로그에 남기지 않는다).
        int holdout = java.nio.file.Files.exists(seed.holdoutQuestions())
                ? evalQuestions.saveAll(evalParser.parse(seed.holdoutQuestions(), Split.HOLDOUT)).size() : 0;

        Summary summary = new Summary(complexId, loaded.demoHousehold().getId(), seedDocs.size(), months,
                test.size(), dev.size(), dev2, dev3, holdout);
        log.info("시드 초기화 완료: {}", summary);
        return summary;
    }

    @Transactional(readOnly = true)
    public boolean isEmpty() {
        Number count = (Number) em.createNativeQuery("SELECT count(*) FROM complex").getSingleResult();
        return count.longValue() == 0;
    }
}
