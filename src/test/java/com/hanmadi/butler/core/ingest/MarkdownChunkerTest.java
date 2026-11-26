package com.hanmadi.butler.core.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.hanmadi.butler.core.ingest.MarkdownChunker.Chunk;

class MarkdownChunkerTest {

    final MarkdownChunker chunker = new MarkdownChunker();
    final SeedDocumentReader reader = new SeedDocumentReader();

    Map<String, List<Chunk>> chunksByDoc() {
        return reader.readAll(Path.of("seed/docs")).stream()
                .collect(Collectors.toMap(SeedDocumentReader.SeedDocument::docNo, d -> chunker.chunk(d.body())));
    }

    @Test
    void 시드_문서별_청크_수() {
        var byDoc = chunksByDoc();
        assertThat(byDoc.get("01")).hasSize(13);   // 조문 단위
        assertThat(byDoc.get("02")).hasSize(3);
        assertThat(byDoc.get("03")).hasSize(3);
        assertThat(byDoc.get("04")).hasSize(4);    // 공통·독서실·피트니스·게스트룸
        assertThat(byDoc.get("09")).hasSize(3);
        for (String notice : List.of("05", "06", "07", "08", "10")) {
            assertThat(byDoc.get(notice)).as(notice).hasSize(1);
        }
        assertThat(byDoc.values().stream().mapToInt(List::size).sum()).isEqualTo(31);
    }

    @Test
    void 관리규약은_조문_번호가_섹션에_붙는다() {
        var c01 = chunksByDoc().get("01");
        Chunk fee = c01.stream().filter(c -> c.text().startsWith("제12조")).findFirst().orElseThrow();
        assertThat(fee.section()).isEqualTo("제2장 관리비 · 제12조(연체료)");
        assertThat(fee.text()).contains("연 12퍼센트");
    }

    @Test
    void 제목과_안내_줄은_청크에서_빠진다() {
        chunksByDoc().values().stream().flatMap(List::stream).forEach(c -> {
            assertThat(c.text()).doesNotStartWith("# ");
            assertThat(c.text()).doesNotContain("※");
        });
    }

    @Test
    void 독서실_섹션은_규칙_세_줄을_담는다() {
        Chunk reading = chunksByDoc().get("04").stream()
                .filter(c -> "독서실".equals(c.section())).findFirst().orElseThrow();
        assertThat(reading.text().lines()).hasSize(3);
        assertThat(reading.text()).contains("1회 최대 4시간, 하루 최대 8시간");
    }
}
