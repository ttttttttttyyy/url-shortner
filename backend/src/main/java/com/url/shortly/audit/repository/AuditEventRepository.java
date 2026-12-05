package com.url.shortly.audit.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.url.shortly.audit.entity.AuditEvent;
import com.url.shortly.audit.enums.AuditAction;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    Page<AuditEvent> findByAction(AuditAction action, Pageable pageable);

    Page<AuditEvent> findByTargetType(String targetType, Pageable pageable);

    Page<AuditEvent> findByActorId(Long actorId, Pageable pageable);
}
