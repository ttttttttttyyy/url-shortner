package com.url.shortly.shared.domain;

/** Account-wide link counts shared by the dashboard and plan usage views. */
public record UsageSummary(long totalLinks,
                           long activeLinks,
                           long disabledLinks,
                           long blockedLinks,
                           long expiredLinks,
                           long customAliases,
                           long createdLast30Days,
                           int maxLinks) {
}
