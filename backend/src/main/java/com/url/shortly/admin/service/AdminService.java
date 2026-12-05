package com.url.shortly.admin.service;

import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.links.entity.Link;
import com.url.shortly.moderation.entity.LinkReport;

import com.url.shortly.links.entity.LinkStatus;
import com.url.shortly.moderation.enums.ReportStatus;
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

    record AdminUserData(java.util.List<com.url.shortly.identity.entity.AppUser> users,
                         long total, int pages) {
    }

    record AdminLinkData(java.util.List<com.url.shortly.links.entity.Link> links,
                         long total, int pages) {
    }

    record AdminReportData(java.util.List<com.url.shortly.moderation.entity.LinkReport> reports,
                           long total, int pages) {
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
