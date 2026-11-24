package com.url.shortly.Repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.url.shortly.Entities.AuditEvent;
import com.url.shortly.enums.AuditAction;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    Page<AuditEvent> findByAction(AuditAction action, Pageable pageable);

    Page<AuditEvent> findByTargetType(String targetType, Pageable pageable);

    Page<AuditEvent> findByActorId(Long actorId, Pageable pageable);
}
