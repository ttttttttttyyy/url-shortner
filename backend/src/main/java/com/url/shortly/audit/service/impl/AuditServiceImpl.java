package com.url.shortly.audit.service.impl;

import java.time.Clock;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.audit.dto.AuditEventView;
import com.url.shortly.audit.entity.AuditEvent;
import com.url.shortly.audit.repository.AuditEventRepository;
import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.audit.service.AuditService;

/** FR-18: writes are append-only; the API exposes no update/delete path. */
@Service
public class AuditServiceImpl implements AuditService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_DETAILS_LENGTH = 1000;

    private final AuditEventRepository events;
    private final Clock clock;

    public AuditServiceImpl(AuditEventRepository events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    /**
     * Joins the caller's transaction when one exists; uses its own transaction
     * for system events emitted by an isolated provisioning call.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditAction action, Long actorId, String targetType,
                       Long targetId, String details) {
        AuditEvent event = new AuditEvent();
        event.setAction(action);
        event.setActorId(actorId);
        event.setTargetType(targetType);
        event.setTargetId(targetId);
        event.setDetails(truncate(details));
        event.setOccurredAt(clock.instant());
        events.save(event);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditEventView> search(AuditAction action, String targetType,
                                       Long actorId, int page, int size) {
        PageRequest pageable = PageRequest.of(
                Math.max(0, page),
                Math.min(MAX_PAGE_SIZE, Math.max(1, size)),
                Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id")));

        if (action != null) {
            return events.findByAction(action, pageable).map(AuditEventView::from);
        }
        if (targetType != null && !targetType.isBlank()) {
            return events.findByTargetType(targetType, pageable).map(AuditEventView::from);
        }
        if (actorId != null) {
            return events.findByActorId(actorId, pageable).map(AuditEventView::from);
        }
        return events.findAll(pageable).map(AuditEventView::from);
    }

    private static String truncate(String details) {
        if (details == null || details.length() <= MAX_DETAILS_LENGTH) {
            return details;
        }
        return details.substring(0, MAX_DETAILS_LENGTH);
    }
}
