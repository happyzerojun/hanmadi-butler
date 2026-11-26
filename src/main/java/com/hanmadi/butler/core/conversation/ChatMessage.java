package com.hanmadi.butler.core.conversation;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "chat_message")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private ChatSession session;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MessageRole role;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    /** DOCS·ENERGY·RESERVATION·OUT_OF_SCOPE */
    @Column(length = 20)
    private String route;

    @Column(name = "not_found", nullable = false)
    private boolean notFound;

    /** [{doc, section, text, score}] */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode citations;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ChatMessage() {
    }

    public ChatMessage(ChatSession session, MessageRole role, String content, String route, boolean notFound,
                       JsonNode citations, LocalDateTime createdAt) {
        this.session = session;
        this.role = role;
        this.content = content;
        this.route = route;
        this.notFound = notFound;
        this.citations = citations;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public ChatSession getSession() { return session; }
    public MessageRole getRole() { return role; }
    public String getContent() { return content; }
    public String getRoute() { return route; }
    public boolean isNotFound() { return notFound; }
    public JsonNode getCitations() { return citations; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
