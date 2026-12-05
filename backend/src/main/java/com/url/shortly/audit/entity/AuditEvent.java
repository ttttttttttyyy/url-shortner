package com.url.shortly.audit.entity;

import java.time.Instant;

import com.url.shortly.audit.enums.AuditAction;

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

/** Immutable audit record: actor, action, target and time (FR-18). */
@Entity
@Table(name = "audit_event", indexes = {
        @Index(name = "idx_audit_event_time", columnList = "occurred_at"),
        @Index(name = "idx_audit_event_action", columnList = "action, occurred_at"),
        @Index(name = "idx_audit_event_target", columnList = "target_type, target_id, occurred_at"),
        @Index(name = "idx_audit_event_actor", columnList = "actor_id, occurred_at")
})
@Getter
@Setter
@NoArgsConstructor
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Null for system-initiated actions such as a PayPal webhook. */
    @Column(name = "actor_id")
    private Long actorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private AuditAction action;

    @Column(name = "target_type", nullable = false, length = 32)
    private String targetType;

    @Column(name = "target_id")
    private Long targetId;

    @Column(length = 1000)
    private String details;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
