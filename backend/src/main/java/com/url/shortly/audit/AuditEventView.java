package com.url.shortly.audit;

import java.time.Instant;

import com.url.shortly.audit.AuditEvent;
import com.url.shortly.audit.AuditAction;

/** Append-only audit record projection (FR-18). */
public record AuditEventView(Long id, Long actorId, AuditAction action,
                             String targetType, Long targetId, String details,
                             Instant occurredAt) {

    public static AuditEventView from(AuditEvent event) {
        return new AuditEventView(
                event.getId(), event.getActorId(), event.getAction(),
                event.getTargetType(), event.getTargetId(), event.getDetails(),
                event.getOccurredAt());
    }
}
