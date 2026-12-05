package com.url.shortly.admin.service;

import java.time.Instant;

import com.url.shortly.shared.domain.ReportStatus;

/** Consumer-owned seam for the abuse-report queue in FR-16. */
public interface AdminReportPort {

    AdminService.AdminReportData list(int page, int size, ReportStatus status);

    void resolve(Long reportId, ReportStatus status, Long actorId, Instant resolvedAt);

    long countOpen();
}
