package com.hanmadi.butler.core.search;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 로컬 임베딩 설정. 모델 파일이 없으면 벡터 검색은 꺼지고 BM25만 동작한다(경고 로그).
 * 모델은 ./gradlew downloadModel 로 받는다.
 */
@ConfigurationProperties(prefix = "app.embedding")
public record EmbeddingProperties(boolean enabled, Path modelDir, String modelFileName, int maxTokens) {

    public EmbeddingProperties {
        if (modelDir == null) {
            modelDir = Path.of(".cache/models/multilingual-e5-small");
        }
        if (modelFileName == null || modelFileName.isBlank()) {
            modelFileName = "model_qint8_avx512_vnni.onnx";
        }
        if (maxTokens <= 0) {
            maxTokens = 512;
        }
    }

    public Path modelFile() { return modelDir.resolve(modelFileName); }
    public Path tokenizerFile() { return modelDir.resolve("tokenizer.json"); }
}
