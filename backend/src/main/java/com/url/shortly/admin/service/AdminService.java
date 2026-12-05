package com.url.shortly.admin.service;

import java.util.List;

import com.url.shortly.admin.dto.AdminLinkView;
import com.url.shortly.admin.dto.AdminReportView;
import com.url.shortly.admin.dto.AdminUserView;
import com.url.shortly.shared.domain.LinkStatus;
import com.url.shortly.shared.domain.ReportStatus;
import com.url.shortly.shared.domain.UserStatus;

/** FR-16: administrator operations. All callers must hold ROLE_ADMIN. */
public interface AdminService {

    AdminUserData listUsers(int page, int size);

    AdminUserData setUserStatus(Long userId, UserStatus status, Long actorId);

    AdminLinkData listLinks(int page, int size, LinkStatus status);

    AdminLinkData moderateLink(Long linkId, LinkStatus status, Long actorId);

    AdminReportData listReports(int page, int size, ReportStatus status);

    AdminReportData resolveReport(Long reportId, ReportStatus status, Long actorId);

    PlatformMetrics metrics();

    /** Admin-owned projections; provider features map their entities to these. */
    record AdminUserData(List<AdminUserView> users, long total, int pages) {
    }

    record AdminLinkData(List<AdminLinkView> links, long total, int pages) {
    }

    record AdminReportData(List<AdminReportView> reports, long total, int pages) {
    }

    record PlatformMetrics(
            long totalUsers,
            long activeUsers,
            long disabledUsers,
            long totalLinks,
            long activeLinks,
            long disabledLinks,
            long blockedLinks,
            long deletedLinks,
            long expiredLinks,
            long totalClicks,
            long clicksLast30Days,
            long openReports) {
    }
}
