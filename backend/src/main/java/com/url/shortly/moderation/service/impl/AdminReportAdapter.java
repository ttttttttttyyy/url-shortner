package com.url.shortly.moderation.service.impl;

import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

import com.url.shortly.admin.dto.AdminReportView;
import com.url.shortly.admin.service.AdminReportPort;
import com.url.shortly.admin.service.AdminService.AdminReportData;
import com.url.shortly.admin.support.AdminPaging;
import com.url.shortly.moderation.entity.LinkReport;
import com.url.shortly.shared.domain.ReportStatus;
import com.url.shortly.moderation.repository.LinkReportRepository;
import com.url.shortly.shared.error.exceptions.AdminResourceNotFoundException;

/** Implements the admin report port with moderation's own persistence model. */
@Service
public class AdminReportAdapter implements AdminReportPort {

    private final LinkReportRepository reports;

    public AdminReportAdapter(LinkReportRepository reports) {
        this.reports = reports;
    }

    @Override
    public AdminReportData list(int page, int size, ReportStatus status) {
        Page<LinkReport> result = status == null
                ? reports.findAll(AdminPaging.request(page, size))
                : reports.findByStatus(status, AdminPaging.request(page, size));
        return new AdminReportData(
                result.getContent().stream()
                        .map(r -> new AdminReportView(r.getId(), r.getLinkId(), r.getReason(),
                                r.getDetails(), r.getStatus(), r.getCreatedAt(),
                                r.getResolvedAt(), r.getResolvedBy()))
                        .toList(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public void resolve(Long reportId, ReportStatus status, Long actorId, Instant resolvedAt) {
        LinkReport report = reports.findById(reportId)
                .orElseThrow(() -> new AdminResourceNotFoundException("Report"));
        report.setStatus(status);
        report.setResolvedAt(resolvedAt);
        report.setResolvedBy(actorId);
        reports.saveAndFlush(report);
    }

    @Override
    public long countOpen() {
        return reports.countByStatus(ReportStatus.OPEN);
    }
}
