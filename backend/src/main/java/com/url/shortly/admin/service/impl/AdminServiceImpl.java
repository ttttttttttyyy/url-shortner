package com.url.shortly.admin.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.links.entity.Link;
import com.url.shortly.moderation.entity.LinkReport;
import com.url.shortly.links.entity.LinkStatus;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.analytics.repository.ClickEventRepository;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.moderation.repository.LinkReportRepository;
import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.moderation.enums.ReportStatus;
import com.url.shortly.shared.domain.UserStatus;
import com.url.shortly.admin.service.AdminService;
import com.url.shortly.audit.service.AuditService;
import com.url.shortly.shared.error.exceptions.InvalidAdminActionException;
import com.url.shortly.shared.error.exceptions.AdminResourceNotFoundException;

/** FR-16: user, link, report administration and platform metrics. */
@Service
public class AdminServiceImpl implements AdminService {

    private static final int MAX_PAGE_SIZE = 100;

    private final AppUserRepository users;
    private final LinkRepository links;
    private final LinkReportRepository reports;
    private final ClickEventRepository clicks;
    private final AuditService audit;
    private final Clock clock;

    public AdminServiceImpl(AppUserRepository users, LinkRepository links,
                           LinkReportRepository reports, ClickEventRepository clicks,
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
        Page<AppUser> result = users.findAll(pageable(page, size, "createdAt"));
        return new AdminUserData(result.getContent(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    @Transactional
    public AdminUserData setUserStatus(Long userId, UserStatus status, Long actorId) {
        AppUser user = users.findById(userId)
                .orElseThrow(() -> new AdminResourceNotFoundException("User"));
        UserStatus previous = user.getStatus();
        user.setStatus(status);
        users.saveAndFlush(user);
        audit.record(AuditAction.USER_STATUS_CHANGED, actorId, "USER", userId,
                previous + " -> " + status);
        return listUsers(0, 20);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminLinkData listLinks(int page, int size, LinkStatus status) {
        Page<Link> result = status == null
                ? links.findAll(pageable(page, size, "createdAt"))
                : links.findByStatus(status, pageable(page, size, "createdAt"));
        return new AdminLinkData(result.getContent(), result.getTotalElements(), result.getTotalPages());
    }

    /**
     * Moderation can BLOCK or restore an ACTIVE link; DELETED is a per-owner
     * lifecycle state that admins should not fabricate.
     */
    @Override
    @Transactional
    public AdminLinkData moderateLink(Long linkId, LinkStatus status, Long actorId) {
        if (status == LinkStatus.DELETED) {
            throw new InvalidAdminActionException("Admins cannot mark links deleted");
        }
        Link link = links.findById(linkId)
                .orElseThrow(() -> new AdminResourceNotFoundException("Link"));
        // A soft-deleted link cannot be moderated back into the dashboard:
        // FR-03 resolution would still treat deletedAt as authoritative, while
        // the dashboard (which filters on status only) would show it as live.
        if (link.getDeletedAt() != null) {
            throw new InvalidAdminActionException("Soft-deleted links cannot be moderated");
        }
        LinkStatus previous = link.getStatus();
        link.setStatus(status);
        links.saveAndFlush(link);
        audit.record(AuditAction.LINK_MODERATED, actorId, "LINK", linkId,
                previous + " -> " + status);
        return listLinks(0, 20, null);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminReportData listReports(int page, int size, ReportStatus status) {
        Page<LinkReport> result = status == null
                ? reports.findAll(pageable(page, size, "createdAt"))
                : reports.findByStatus(status, pageable(page, size, "createdAt"));
        return new AdminReportData(
                result.getContent(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    @Transactional
    public AdminReportData resolveReport(Long reportId, ReportStatus status, Long actorId) {
        if (status == ReportStatus.OPEN) {
            throw new InvalidAdminActionException("A report cannot be reopened by setting OPEN");
        }
        LinkReport report = reports.findById(reportId)
                .orElseThrow(() -> new AdminResourceNotFoundException("Report"));
        report.setStatus(status);
        report.setResolvedAt(clock.instant());
        report.setResolvedBy(actorId);
        reports.saveAndFlush(report);
        audit.record(AuditAction.REPORT_RESOLVED, actorId, "REPORT", reportId, status.name());
        return listReports(0, 20, null);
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
                links.countByExpiresAtNotNullAndExpiresAtLessThanAndStatus(now, LinkStatus.ACTIVE),
                clicks.count(),
                clicks.countByOccurredAtGreaterThan(now.minus(Duration.ofDays(30))),
                reports.countByStatus(ReportStatus.OPEN));
    }

    private static PageRequest pageable(int page, int size, String property) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));
        return PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.desc(property)));
    }
}
