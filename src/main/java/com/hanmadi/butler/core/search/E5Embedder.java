package com.hanmadi.butler.core.search;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;

/**
 * multilingual-e5-small(384차원) 로컬 임베딩. 외부 API를 쓰지 않는다.
 * e5 규칙: 문서는 "passage: ", 질의는 "query: " 접두어. 평균 풀링 후 L2 정규화.
 * 결과 재현을 위해 연산 스레드를 1개로 고정한다. 모델은 처음 쓸 때 한 번만 올린다.
 * 추론은 여러 요청이 동시에 한다(OrtSession.run과 토크나이저는 상태를 바꾸지 않는다). 예전의 synchronized 추론은
 * 요청을 한 줄로 세워 동시 10개에서 p50이 약 6배가 됐다(docs/eval/concurrency.md). 읽기·쓰기 락은 종료 중 해제만 막는다.
 */
@Component
public class E5Embedder {

    public static final int DIM = 384;
    private static final Logger log = LoggerFactory.getLogger(E5Embedder.class);

    private final EmbeddingProperties props;
    private volatile boolean loaded;
    private OrtEnvironment env;
    private OrtSession session;
    private HuggingFaceTokenizer tokenizer;
    private boolean needsTokenTypeIds;
    private final ReadWriteLock lifecycle = new ReentrantReadWriteLock();
    private boolean closed;

    public E5Embedder(EmbeddingProperties props) {
        this.props = props;
    }

    /** 모델 파일이 있고 설정이 켜져 있으면 true. */
    public boolean available() {
        return props.enabled() && Files.exists(props.modelFile()) && Files.exists(props.tokenizerFile());
    }

    public float[] embedQuery(String text) {
        return embed(List.of("query: " + text))[0];
    }

    public float[][] embedPassages(List<String> texts) {
        return embed(texts.stream().map(t -> "passage: " + t).toList());
    }

    private void load() {
        if (!loaded) {
            loadOnce();
        }
    }

    private synchronized void loadOnce() {
        if (loaded) {
            return;
        }
        if (!available()) {
            throw new IllegalStateException("임베딩 모델이 없다. ./gradlew downloadModel 을 실행하라: "
                    + props.modelDir().toAbsolutePath());
        }
        try {
            // DJL 네이티브 캐시를 저장소 안(.cache/djl)에 둔다. 한글 사용자 경로 회피.
            if (System.getProperty("DJL_CACHE_DIR") == null) {
                System.setProperty("DJL_CACHE_DIR", Path.of(".cache/djl").toAbsolutePath().toString());
            }
            tokenizer = HuggingFaceTokenizer.newInstance(props.tokenizerFile(),
                    Map.of("maxLength", String.valueOf(props.maxTokens()), "truncation", "true",
                            "padding", "false"));
            env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(1);
            opts.setInterOpNumThreads(1);
            // 메모리가 빠듯한 노트북(8GB) 대응: 메모리 아레나·패턴 캐시를 끈다.
            opts.setCPUArenaAllocator(false);
            opts.setMemoryPatternOptimization(false);
            session = env.createSession(props.modelFile().toString(), opts);
            needsTokenTypeIds = session.getInputNames().contains("token_type_ids");
            loaded = true;
            log.info("임베딩 모델 로드: {} (입력 {})", props.modelFile(), session.getInputNames());
        } catch (Exception e) {
            throw new IllegalStateException("임베딩 모델을 올리지 못했다", e);
        }
    }

    private float[][] embed(List<String> texts) {
        load();
        float[][] out = new float[texts.size()][];
        for (int i = 0; i < texts.size(); i++) {
            out[i] = embedOne(texts.get(i));
        }
        return out;
    }

    /** 한 문장씩 넣는다(패딩이 없어 배치 크기와 무관하게 같은 값이 나온다). */
    private float[] embedOne(String text) {
        lifecycle.readLock().lock();
        try {
            if (closed) {
                throw new IllegalStateException("임베딩 모델이 이미 해제됐다");
            }
            return infer(text);
        } finally {
            lifecycle.readLock().unlock();
        }
    }

    private float[] infer(String text) {
        Encoding enc = tokenizer.encode(text);
        long[] ids = enc.getIds();
        long[] mask = enc.getAttentionMask();
        long[][] idsB = {ids};
        long[][] maskB = {mask};
        try (OnnxTensor idsT = OnnxTensor.createTensor(env, idsB);
             OnnxTensor maskT = OnnxTensor.createTensor(env, maskB);
             OnnxTensor typeT = needsTokenTypeIds ? OnnxTensor.createTensor(env, new long[1][ids.length]) : null) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            inputs.put("input_ids", idsT);
            inputs.put("attention_mask", maskT);
            if (typeT != null) {
                inputs.put("token_type_ids", typeT);
            }
            try (OrtSession.Result result = session.run(inputs)) {
                float[][][] hidden = (float[][][]) result.get(0).getValue();
                return meanPoolNormalize(hidden[0], mask);
            }
        } catch (OrtException e) {
            throw new IllegalStateException("임베딩 계산 실패", e);
        }
    }

    static float[] meanPoolNormalize(float[][] tokens, long[] mask) {
        int dim = tokens[0].length;
        double[] sum = new double[dim];
        int n = 0;
        for (int t = 0; t < tokens.length; t++) {
            if (mask[t] == 0) {
                continue;
            }
            n++;
            for (int d = 0; d < dim; d++) {
                sum[d] += tokens[t][d];
            }
        }
        double norm = 0;
        for (int d = 0; d < dim; d++) {
            sum[d] /= Math.max(n, 1);
            norm += sum[d] * sum[d];
        }
        norm = Math.sqrt(norm);
        float[] v = new float[dim];
        for (int d = 0; d < dim; d++) {
            v[d] = (float) (sum[d] / norm);
        }
        return v;
    }

    @PreDestroy
    void close() throws OrtException {
        lifecycle.writeLock().lock();
        try {
            closed = true;
            if (session != null) {
                session.close();
            }
            if (tokenizer != null) {
                tokenizer.close();
            }
        } finally {
            lifecycle.writeLock().unlock();
        }
    }
}
