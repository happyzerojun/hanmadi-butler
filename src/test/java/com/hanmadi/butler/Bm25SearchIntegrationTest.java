package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.hanmadi.butler.common.Hashes;
import com.hanmadi.butler.core.eval.EvalEnums.ExpectedKind;
import com.hanmadi.butler.core.eval.EvalEnums.Split;
import com.hanmadi.butler.core.eval.EvalQuestionRepository;
import com.hanmadi.butler.core.ingest.Doc;
import com.hanmadi.butler.core.ingest.DocRepository;
import com.hanmadi.butler.core.ingest.IndexingService;
import com.hanmadi.butler.core.ingest.SeedDocumentReader;
import com.hanmadi.butler.core.search.Bm25Index;
import com.hanmadi.butler.core.search.ScoredChunk;
import com.hanmadi.butler.demo.DemoResetService;

@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class Bm25SearchIntegrationTest {

    @Autowired DemoResetService reset;
    @Autowired Bm25Index bm25;
    @Autowired EvalQuestionRepository questions;
    @Autowired DocRepository docs;
    @Autowired IndexingService indexing;
    @Autowired SeedDocumentReader reader;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void 초기화하면_청크_31개가_색인된다() {
        assertThat(bm25.size()).isEqualTo(31);
    }

    @Test
    void 시험_문서_문항의_BM25_순위를_출력하고_명확한_문항은_1위다() {
        var docQuestions = questions.findBySplitOrderById(Split.TEST).stream()
                .filter(q -> q.getExpectedKind() == ExpectedKind.DOC).toList();
        System.out.println("문항 | 정답 | 동의어 끔 상위 | 동의어 켬 상위");
        for (var q : docQuestions) {
            System.out.printf("%s | %s | %s | %s%n", q.getCode(), q.getExpectedDocNo(),
                    topDocs(q.getText(), false), topDocs(q.getText(), true));
        }
        assertThat(top1("밤 10시 이후 층간소음 기준이 몇 데시벨이야?", true)).isEqualTo("02");
        assertThat(top1("비닐은 무슨 요일에 버려?", true)).isEqualTo("07");
        assertThat(top1("관리비 연체료는 몇 퍼센트야?", true)).isEqualTo("01");
        assertThat(top1("도배 하자는 몇 년까지 보수받아?", true)).isEqualTo("10");
    }

    @Test
    void 동의어를_켜면_엘리베이터_질문이_승강기_공지를_찾는다() {
        assertThat(top1("102동 엘리베이터 점검 언제야?", true)).isEqualTo("06");
    }

    @Test
    void 같은_문서를_다시_색인하면_바뀐_청크가_없다() {
        Doc doc06 = docs.findByComplexIdAndDocNo(1L, "06").orElseThrow();
        var result = indexing.index(doc06);
        assertThat(result.added()).isZero();
        assertThat(result.removed()).isZero();
        assertThat(result.skipped()).isEqualTo(1);
    }

    @Test
    void 새_공지를_올리면_바로_검색된다() {
        String q = "주차장 도장 공사 언제야?";
        assertThat(top1(q, true)).isNotEqualTo("11");

        var notice = reader.read(Path.of("seed/demo/11_공지_주차장도장공사.md"));
        Doc doc = docs.save(new Doc(1L, notice.docNo(), notice.title(), notice.docType(), notice.body(),
                Hashes.sha256(notice.body()), notice.sourcePath(), LocalDateTime.of(2026, 11, 30, 10, 0)));
        var result = indexing.index(doc);

        assertThat(result.added()).isEqualTo(1);
        assertThat(top1(q, true)).isEqualTo("11");
    }

    private String top1(String q, boolean syn) {
        List<ScoredChunk> hits = bm25.search(q, 1, syn);
        return hits.isEmpty() ? "-" : hits.get(0).docNo();
    }

    private String topDocs(String q, boolean syn) {
        return bm25.search(q, 5, syn).stream()
                .map(h -> h.docNo() + String.format("(%.2f)", h.score()))
                .toList().toString();
    }
}
