package com.hanmadi.butler.core.search;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * pgvector 코사인 정확 검색(인덱스 없이 전수 비교, 설계 4.2). score = 코사인 유사도(1 - 거리).
 */
@Component
public class VectorSearch {

    private final JdbcTemplate jdbc;
    private final E5Embedder embedder;

    public VectorSearch(JdbcTemplate jdbc, E5Embedder embedder) {
        this.jdbc = jdbc;
        this.embedder = embedder;
    }

    public boolean available() {
        return embedder.available();
    }

    /** @return 질문 임베딩. 모델이 없으면 null. 한 요청에서 검색과 형광펜이 같은 값을 나눠 쓴다. */
    public float[] embed(String query) {
        return available() ? embedder.embedQuery(query) : null;
    }

    public List<ScoredChunk> search(Long complexId, float[] queryVector, int k) {
        if (queryVector == null) {
            return List.of();
        }
        String vec = toLiteral(queryVector);
        return jdbc.query("""
                SELECT c.id, d.id AS doc_id, d.doc_no, d.title, c.section, c.text, c.ordinal,
                       1 - (c.embedding <=> CAST(? AS vector)) AS sim
                FROM doc_chunk c JOIN doc d ON d.id = c.doc_id
                WHERE d.complex_id = ? AND c.embedding IS NOT NULL
                ORDER BY c.embedding <=> CAST(? AS vector), d.doc_no, c.ordinal
                LIMIT ?
                """,
                (rs, i) -> new ScoredChunk(rs.getLong("id"), rs.getLong("doc_id"), rs.getString("doc_no"),
                        rs.getString("title"), rs.getString("section"), rs.getString("text"), rs.getInt("ordinal"),
                        rs.getDouble("sim")),
                vec, complexId, vec, k);
    }

    public static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
