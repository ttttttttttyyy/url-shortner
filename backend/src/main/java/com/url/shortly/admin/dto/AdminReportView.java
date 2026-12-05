package com.url.shortly.admin.dto;

import java.time.Instant;

import com.url.shortly.shared.domain.ReportStatus;

/** Admin projection of an abuse report. The reporter hash is not exposed. */
public record AdminReportView(Long id, Long linkId, String reason, String details,
                              ReportStatus status, Instant createdAt,
                              Instant resolvedAt, Long resolvedBy) {
}
