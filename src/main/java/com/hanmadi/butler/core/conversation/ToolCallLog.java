package com.hanmadi.butler.core.conversation;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 어떤 도구를 어떤 인자로 불러 무엇을 받았는지. 화면의 도구 호출 패널과 평가에 쓴다. */
@Entity
@Table(name = "tool_call_log")
public class ToolCallLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false)
    private ChatMessage message;

    @Column(name = "tool_name", nullable = false, length = 50)
    private String toolName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private JsonNode args;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode result;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ToolCallLog() {
    }

    public ToolCallLog(ChatMessage message, String toolName, JsonNode args, JsonNode result, Integer latencyMs,
                       LocalDateTime createdAt) {
        this.message = message;
        this.toolName = toolName;
        this.args = args;
        this.result = result;
        this.latencyMs = latencyMs;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public ChatMessage getMessage() { return message; }
    public String getToolName() { return toolName; }
    public JsonNode getArgs() { return args; }
    public JsonNode getResult() { return result; }
    public Integer getLatencyMs() { return latencyMs; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
