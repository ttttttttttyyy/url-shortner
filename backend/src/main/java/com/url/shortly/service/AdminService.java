package com.url.shortly.service;

import com.url.shortly.Entities.LinkStatus;
import com.url.shortly.enums.ReportStatus;
import com.url.shortly.enums.UserStatus;

/** FR-16: administrator operations. All callers must hold ROLE_ADMIN. */
public interface AdminService {

    AdminUserData listUsers(int page, int size);

    AdminUserData setUserStatus(Long userId, UserStatus status, Long actorId);

    AdminLinkData listLinks(int page, int size, LinkStatus status);

    AdminLinkData moderateLink(Long linkId, LinkStatus status, Long actorId);

    AdminReportData listReports(int page, int size, ReportStatus status);

    AdminReportData resolveReport(Long reportId, ReportStatus status, Long actorId);

    PlatformMetrics metrics();

    record AdminUserData(java.util.List<com.url.shortly.Entities.AppUser> users,
                         long total, int pages) {
    }

    record AdminLinkData(java.util.List<com.url.shortly.Entities.Link> links,
                         long total, int pages) {
    }

    record AdminReportData(java.util.List<com.url.shortly.Entities.LinkReport> reports,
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
