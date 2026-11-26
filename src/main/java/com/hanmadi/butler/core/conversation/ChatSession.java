package com.hanmadi.butler.core.conversation;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 대화 세션. 세대는 id 값으로만 참조한다(core는 도메인을 모른다). */
@Entity
@Table(name = "chat_session")
public class ChatSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false)
    private Long householdId;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    protected ChatSession() {
    }

    public ChatSession(Long householdId, LocalDateTime startedAt) {
        this.householdId = householdId;
        this.startedAt = startedAt;
    }

    public Long getId() { return id; }
    public Long getHouseholdId() { return householdId; }
    public LocalDateTime getStartedAt() { return startedAt; }
}
