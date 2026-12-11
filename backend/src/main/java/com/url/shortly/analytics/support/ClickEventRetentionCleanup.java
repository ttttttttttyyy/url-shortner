package com.url.shortly.analytics.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.analytics.repository.ClickEventRepository;
import com.url.shortly.shared.config.AppProperties;

/**
 * Retention purge for stored click events (FR-09). Rows only ever carry a
 * salted visitor hash, and reporting reads are already bounded by the same
 * window, so expired events can be hard-deleted without changing any result.
 * A non-positive retention window disables purging entirely.
 */
@Component
public class ClickEventRetentionCleanup {

    private static final Logger log = LoggerFactory.getLogger(ClickEventRetentionCleanup.class);

    private final ClickEventRepository clicks;
    private final AppProperties properties;
    private final Clock clock;

    public ClickEventRetentionCleanup(ClickEventRepository clicks, AppProperties properties, Clock clock) {
        this.clicks = clicks;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "0 37 3 * * *")
    @Transactional
    public void purgeExpiredClickEvents() {
        AppProperties.Analytics analytics = properties.analytics();
        int retentionDays = analytics == null ? 0 : analytics.retentionDays();
        if (retentionDays <= 0) {
            return;
        }
        Instant cutoff = clock.instant().minus(Duration.ofDays(retentionDays));
        int deleted = clicks.deleteByOccurredAtBefore(cutoff);
        if (deleted > 0) {
            log.info("Purged {} click events older than {}", deleted, cutoff);
        }
    }
}
