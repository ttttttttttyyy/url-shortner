package com.url.shortly.admin.dto;

import java.time.Instant;

import com.url.shortly.moderation.entity.LinkReport;
import com.url.shortly.moderation.enums.ReportStatus;

/** Admin projection of an abuse report. The reporter hash is not exposed. */
public record AdminReportView(Long id, Long linkId, String reason, String details,
                              ReportStatus status, Instant createdAt,
                              Instant resolvedAt, Long resolvedBy) {

    public static AdminReportView from(LinkReport report) {
        return new AdminReportView(
                report.getId(), report.getLinkId(), report.getReason(), report.getDetails(),
                report.getStatus(), report.getCreatedAt(), report.getResolvedAt(),
                report.getResolvedBy());
    }
}
