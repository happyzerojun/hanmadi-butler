package com.hanmadi.butler.core.llm;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * record 모드에서 저장하고 replay 모드에서 돌려주는 LLM 응답.
 * inputHash = SHA-256(정규화 요청: model, promptVersion, system, messages, temperature).
 * 프롬프트를 바꾸면 해시가 바뀌므로 재녹화가 필요하다(설계 5.3).
 */
@Entity
@Table(name = "llm_recording")
public class LlmRecording {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scenario_key", nullable = false, length = 50)
    private String scenarioKey;

    @Column(name = "input_hash", nullable = false, length = 64)
    private String inputHash;

    @Column(name = "prompt_version", nullable = false, length = 20)
    private String promptVersion;

    @Column(nullable = false, length = 100)
    private String model;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private JsonNode request;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private JsonNode response;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    protected LlmRecording() {
    }

    public LlmRecording(String scenarioKey, String inputHash, String promptVersion, String model, JsonNode request,
                        JsonNode response, LocalDateTime recordedAt) {
        this.scenarioKey = scenarioKey;
        this.inputHash = inputHash;
        this.promptVersion = promptVersion;
        this.model = model;
        this.request = request;
        this.response = response;
        this.recordedAt = recordedAt;
    }

    public Long getId() { return id; }
    public String getScenarioKey() { return scenarioKey; }
    public String getInputHash() { return inputHash; }
    public String getPromptVersion() { return promptVersion; }
    public String getModel() { return model; }
    public JsonNode getRequest() { return request; }
    public JsonNode getResponse() { return response; }
    public LocalDateTime getRecordedAt() { return recordedAt; }
}
