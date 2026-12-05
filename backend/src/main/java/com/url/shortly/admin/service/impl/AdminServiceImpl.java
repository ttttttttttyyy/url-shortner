package com.url.shortly.admin.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.admin.service.AdminClickPort;
import com.url.shortly.admin.service.AdminLinkPort;
import com.url.shortly.admin.service.AdminReportPort;
import com.url.shortly.admin.service.AdminService;
import com.url.shortly.admin.service.AdminUserPort;
import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.audit.service.AuditService;
import com.url.shortly.shared.domain.LinkStatus;
import com.url.shortly.shared.domain.ReportStatus;
import com.url.shortly.shared.domain.UserStatus;
import com.url.shortly.shared.error.exceptions.InvalidAdminActionException;

/** FR-16: orchestration only; persistence stays behind consumer-owned ports. */
@Service
public class AdminServiceImpl implements AdminService {

    private final AdminUserPort users;
    private final AdminLinkPort links;
    private final AdminReportPort reports;
    private final AdminClickPort clicks;
    private final AuditService audit;
    private final Clock clock;

    public AdminServiceImpl(AdminUserPort users, AdminLinkPort links,
                            AdminReportPort reports, AdminClickPort clicks,
                            AuditService audit, Clock clock) {
        this.users = users;
        this.links = links;
        this.reports = reports;
        this.clicks = clicks;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserData listUsers(int page, int size) {
        return users.list(page, size);
    }

    @Override
    @Transactional
    public AdminUserData setUserStatus(Long userId, UserStatus status, Long actorId) {
        UserStatus previous = users.setStatus(userId, status);
        audit.record(AuditAction.USER_STATUS_CHANGED, actorId, "USER", userId,
                previous + " -> " + status);
        return users.list(0, 20);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminLinkData listLinks(int page, int size, LinkStatus status) {
        return links.list(page, size, status);
    }

    /**
     * Moderation can BLOCK or restore an ACTIVE link; DELETED is a per-owner
     * lifecycle state that admins should not fabricate. Soft-deleted links are
     * rejected by the link adapter, which owns that persistence detail.
     */
    @Override
    @Transactional
    public AdminLinkData moderateLink(Long linkId, LinkStatus status, Long actorId) {
        if (status == LinkStatus.DELETED) {
            throw new InvalidAdminActionException("Admins cannot mark links deleted");
        }
        LinkStatus previous = links.setStatus(linkId, status);
        audit.record(AuditAction.LINK_MODERATED, actorId, "LINK", linkId,
                previous + " -> " + status);
        return links.list(0, 20, null);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminReportData listReports(int page, int size, ReportStatus status) {
        return reports.list(page, size, status);
    }

    @Override
    @Transactional
    public AdminReportData resolveReport(Long reportId, ReportStatus status, Long actorId) {
        if (status == ReportStatus.OPEN) {
            throw new InvalidAdminActionException("A report cannot be reopened by setting OPEN");
        }
        reports.resolve(reportId, status, actorId, clock.instant());
        audit.record(AuditAction.REPORT_RESOLVED, actorId, "REPORT", reportId, status.name());
        return reports.list(0, 20, null);
    }

    @Override
    @Transactional(readOnly = true)
    public PlatformMetrics metrics() {
        Instant now = clock.instant();
        return new PlatformMetrics(
                users.count(),
                users.countByStatus(UserStatus.ACTIVE),
                users.countByStatus(UserStatus.DISABLED),
                links.count(),
                links.countByStatus(LinkStatus.ACTIVE),
                links.countByStatus(LinkStatus.DISABLED),
                links.countByStatus(LinkStatus.BLOCKED),
                links.countByStatus(LinkStatus.DELETED),
                links.countExpiredActive(now),
                clicks.count(),
                clicks.countSince(now.minus(Duration.ofDays(30))),
                reports.countOpen());
    }
}
