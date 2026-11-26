package com.hanmadi.butler.core.search;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.ingest.ChunkIndexListener;

import jakarta.annotation.PreDestroy;

/**
 * 한국어 BM25 메모리 인덱스(Lucene + Nori). 원본은 DB의 doc_chunk이고, 이 인덱스는 언제든 다시 만들 수 있다.
 * 필드 가중치: 제목·섹션 2, 본문 1. 점수가 같으면 문서 번호·청크 순서로 정렬해 결과가 항상 같다.
 */
@Component
public class Bm25Index implements ChunkIndexListener {

    private static final String F_CHUNK_ID = "chunkId";
    private static final String F_DOC_ID = "docId";
    private static final String F_DOC_NO = "docNo";
    private static final String F_DOC_TITLE = "docTitle";
    private static final String F_SECTION = "section";
    private static final String F_ORDINAL = "ordinal";
    private static final String F_TITLE = "title";
    private static final String F_BODY = "body";
    private static final float TITLE_BOOST = 2.0f;

    private final KoreanTextAnalyzer analyzer;
    private final SynonymDictionary synonyms;
    private final ByteBuffersDirectory dir = new ByteBuffersDirectory();
    private final IndexWriter writer;
    private DirectoryReader reader;

    public Bm25Index(KoreanTextAnalyzer analyzer, SynonymDictionary synonyms) {
        this.analyzer = analyzer;
        this.synonyms = synonyms;
        try {
            IndexWriterConfig cfg = new IndexWriterConfig(analyzer.analyzer());
            cfg.setSimilarity(new BM25Similarity());
            this.writer = new IndexWriter(dir, cfg);
            writer.commit();
            this.reader = DirectoryReader.open(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void replaceDocument(Long docId, List<IndexedChunk> chunks) {
        try {
            writer.deleteDocuments(new Term(F_DOC_ID, docId.toString()));
            for (IndexedChunk c : chunks) {
                writer.addDocument(toLucene(c));
            }
            commitAndRefresh();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void rebuild(List<IndexedChunk> chunks) {
        try {
            writer.deleteAll();
            for (IndexedChunk c : chunks) {
                writer.addDocument(toLucene(c));
            }
            commitAndRefresh();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized int size() {
        return reader.numDocs();
    }

    /** 질의 토큰(동의어 확장 포함)으로 BM25 상위 k개를 돌려준다. */
    public synchronized List<ScoredChunk> search(String query, int k, boolean useSynonyms) {
        List<String> tokens = analyzer.tokens(query);
        Set<String> terms = new LinkedHashSet<>(tokens);
        if (useSynonyms) {
            terms.addAll(synonyms.expand(tokens));
        }
        if (terms.isEmpty()) {
            return List.of();
        }
        BooleanQuery.Builder q = new BooleanQuery.Builder();
        for (String t : terms) {
            q.add(new BoostQuery(new TermQuery(new Term(F_TITLE, t)), TITLE_BOOST), Occur.SHOULD);
            q.add(new TermQuery(new Term(F_BODY, t)), Occur.SHOULD);
        }
        try {
            IndexSearcher searcher = new IndexSearcher(reader);
            searcher.setSimilarity(new BM25Similarity());
            ScoreDoc[] hits = searcher.search(q.build(), Math.max(k, 1) * 3).scoreDocs;
            StoredFields stored = searcher.storedFields();
            List<ScoredChunk> out = new ArrayList<>();
            for (ScoreDoc h : hits) {
                Document d = stored.document(h.doc);
                out.add(new ScoredChunk(
                        d.getField(F_CHUNK_ID).numericValue().longValue(),
                        Long.valueOf(d.get(F_DOC_ID)),
                        d.get(F_DOC_NO),
                        d.get(F_DOC_TITLE),
                        d.get(F_SECTION),
                        d.get(F_BODY),
                        d.getField(F_ORDINAL).numericValue().intValue(),
                        h.score));
            }
            out.sort(Comparator.comparingDouble(ScoredChunk::score).reversed()
                    .thenComparing(ScoredChunk::docNo)
                    .thenComparingInt(ScoredChunk::ordinal));
            return out.subList(0, Math.min(k, out.size()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Document toLucene(IndexedChunk c) {
        Document d = new Document();
        d.add(new StoredField(F_CHUNK_ID, c.chunkId()));
        d.add(new StringField(F_DOC_ID, c.docId().toString(), Field.Store.YES));
        d.add(new StoredField(F_DOC_NO, c.docNo()));
        d.add(new StoredField(F_DOC_TITLE, c.docTitle()));
        if (c.section() != null) {
            d.add(new StoredField(F_SECTION, c.section()));
        }
        d.add(new StoredField(F_ORDINAL, c.ordinal()));
        String title = c.docTitle() + (c.section() == null ? "" : " " + c.section());
        d.add(new TextField(F_TITLE, title, Field.Store.NO));
        d.add(new TextField(F_BODY, c.text(), Field.Store.YES));
        return d;
    }

    private void commitAndRefresh() throws IOException {
        writer.commit();
        DirectoryReader fresh = DirectoryReader.openIfChanged(reader);
        if (fresh != null) {
            reader.close();
            reader = fresh;
        }
    }

    @PreDestroy
    synchronized void close() throws IOException {
        reader.close();
        writer.close();
        dir.close();
    }
}
