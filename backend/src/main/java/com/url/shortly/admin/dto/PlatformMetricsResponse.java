package com.url.shortly.admin.dto;


import com.url.shortly.admin.service.AdminService.PlatformMetrics;

/** Platform-wide counters for the admin dashboard. */
public record PlatformMetricsResponse(
        long totalUsers, long activeUsers, long disabledUsers,
        long totalLinks, long activeLinks, long disabledLinks,
        long blockedLinks, long deletedLinks, long expiredLinks,
        long totalClicks, long clicksLast30Days, long openReports) {

    public static PlatformMetricsResponse from(PlatformMetrics metrics) {
        return new PlatformMetricsResponse(
                metrics.totalUsers(), metrics.activeUsers(), metrics.disabledUsers(),
                metrics.totalLinks(), metrics.activeLinks(), metrics.disabledLinks(),
                metrics.blockedLinks(), metrics.deletedLinks(), metrics.expiredLinks(),
                metrics.totalClicks(), metrics.clicksLast30Days(), metrics.openReports());
    }
}
