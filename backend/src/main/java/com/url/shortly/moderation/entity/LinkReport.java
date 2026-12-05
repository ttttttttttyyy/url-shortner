package com.url.shortly.moderation.entity;

import java.time.Instant;

import com.url.shortly.moderation.enums.ReportStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A visitor's or user's report about a link (FR-16 triage, FR-17 intake). */
@Entity
@Table(name = "link_report", indexes = {
        @Index(name = "idx_link_report_status", columnList = "status, created_at"),
        @Index(name = "idx_link_report_link", columnList = "link_id")
})
@Getter
@Setter
@NoArgsConstructor
public class LinkReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "link_id", nullable = false)
    private Long linkId;

    @Column(nullable = false, length = 32)
    private String reason;

    @Column(length = 1000)
    private String details;

    @Column(name = "reporter_hash", nullable = false, length = 64)
    private String reporterHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReportStatus status = ReportStatus.OPEN;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolved_by")
    private Long resolvedBy;

    @jakarta.persistence.PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
