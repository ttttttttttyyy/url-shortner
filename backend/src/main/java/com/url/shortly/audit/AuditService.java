package com.url.shortly.audit;

import org.springframework.data.domain.Page;

import com.url.shortly.audit.AuditEvent;
import com.url.shortly.audit.AuditAction;

/** FR-18: append-only recording and querying of sensitive changes. */
public interface AuditService {

    void record(AuditAction action, Long actorId, String targetType,
                Long targetId, String details);

    Page<AuditEvent> search(AuditAction action, String targetType,
                            Long actorId, int page, int size);
}
