package com.url.shortly.audit.service;

import org.springframework.data.domain.Page;

import com.url.shortly.audit.dto.AuditEventView;
import com.url.shortly.audit.enums.AuditAction;

/** FR-18: append-only recording and querying of sensitive changes. */
public interface AuditService {

    void record(AuditAction action, Long actorId, String targetType,
                Long targetId, String details);

    Page<AuditEventView> search(AuditAction action, String targetType,
                            Long actorId, int page, int size);
}
