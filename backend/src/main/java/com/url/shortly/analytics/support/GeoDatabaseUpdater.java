package com.url.shortly.analytics.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.url.shortly.analytics.service.impl.GeoDatabaseManager;

/**
 * Keeps the FR-10 geo database installed and current.
 *
 * <p>A startup check (shortly after boot, off the request path) covers fresh
 * deploys with no database yet; a weekly check covers monthly DB-IP
 * releases without depending on the exact day a release is published. Both
 * delegate to the idempotent {@link GeoDatabaseManager#ensureInstalled()},
 * which is a no-op when the current release is already loaded. Disabling
 * {@code app.analytics.geo-auto-update} removes this job entirely while a
 * pre-seeded database still loads at startup.
 */
@Component
@ConditionalOnProperty(prefix = "app.analytics", name = "geo-auto-update",
        havingValue = "true", matchIfMissing = true)
public class GeoDatabaseUpdater {

    private final GeoDatabaseManager databases;

    public GeoDatabaseUpdater(GeoDatabaseManager databases) {
        this.databases = databases;
    }

    @Scheduled(initialDelayString = "PT10S")
    public void checkAtStartup() {
        databases.ensureInstalled();
    }

    @Scheduled(cron = "0 15 4 * * MON", zone = "UTC")
    public void checkWeekly() {
        databases.ensureInstalled();
    }
}
