package com.hanmadi.butler.domain.defect;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.hanmadi.butler.domain.complex.Household;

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

/** 하자보수 AS 접수. PREVIEW(확인 카드) → RECEIVED(입주민 승인, 접수번호 발급) 또는 CANCELED. */
@Entity
@Table(name = "defect_report")
public class DefectReport {

    public enum Status { PREVIEW, RECEIVED, CANCELED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(nullable = false, length = 20)
    private String category;

    @Column(length = 20)
    private String location;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(nullable = false)
    private boolean urgent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status;

    @Column(name = "receipt_no", length = 30)
    private String receiptNo;

    @Column(name = "contact_by", nullable = false)
    private LocalDate contactBy;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    protected DefectReport() {
    }

    public static DefectReport preview(Household household, String category, String location, String description,
                                       boolean urgent, LocalDate contactBy, LocalDateTime now,
                                       LocalDateTime expiresAt) {
        DefectReport d = new DefectReport();
        d.household = household;
        d.category = category;
        d.location = location;
        d.description = description;
        d.urgent = urgent;
        d.status = Status.PREVIEW;
        d.contactBy = contactBy;
        d.createdAt = now;
        d.expiresAt = expiresAt;
        return d;
    }

    public void receive(String receiptNo, LocalDateTime now) {
        if (status != Status.PREVIEW) {
            throw new IllegalStateException("확인 카드 상태만 접수할 수 있다: " + status);
        }
        this.receiptNo = receiptNo;
        this.status = Status.RECEIVED;
        this.confirmedAt = now;
    }

    public void cancel() {
        if (status == Status.PREVIEW) {
            status = Status.CANCELED;
        }
    }

    public boolean isExpired(LocalDateTime now) {
        return status == Status.PREVIEW && expiresAt != null && !now.isBefore(expiresAt);
    }

    public Long getId() { return id; }
    public Household getHousehold() { return household; }
    public String getCategory() { return category; }
    public String getLocation() { return location; }
    public String getDescription() { return description; }
    public boolean isUrgent() { return urgent; }
    public Status getStatus() { return status; }
    public String getReceiptNo() { return receiptNo; }
    public LocalDate getContactBy() { return contactBy; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
}
