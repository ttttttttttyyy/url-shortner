package com.url.shortly.analytics.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.url.shortly.analytics.entity.ClickEvent;
import com.url.shortly.analytics.repository.ClickEventRepository;
import com.url.shortly.links.entity.Link;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.shared.config.AppProperties;

/**
 * FR-09 retention: click events older than {@code app.analytics.retention-days}
 * are purged nightly; a non-positive window disables purging.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_retention;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.analytics.retention-days=30",
        "app.security.rate-limit.enabled=false"
})
class ClickEventRetentionCleanupTest {

    @Autowired
    private ClickEventRetentionCleanup cleanup;

    @Autowired
    private ClickEventRepository clicks;

    @Autowired
    private LinkRepository links;

    @Test
    @DisplayName("Events older than the retention window are deleted, recent ones kept")
    void purgesOnlyExpiredEvents() {
        Link link = new Link();
        link.setShortCode("retlink1");
        link.setUrl("https://example.com/retention");
        Long linkId = links.saveAndFlush(link).getId();

        Instant now = Instant.now();
        saveClick(linkId, now.minus(Duration.ofDays(31)));
        saveClick(linkId, now.minus(Duration.ofDays(29)));

        cleanup.purgeExpiredClickEvents();

        assertThat(clicks.countByLinkId(linkId)).isEqualTo(1);
        assertThat(clicks.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("A non-positive retention window disables purging")
    void disabledWhenRetentionNotPositive() {
        ClickEventRepository repository = mock(ClickEventRepository.class);
        AppProperties properties = new AppProperties(
                null, null, null, null, null, null,
                new AppProperties.Analytics(Duration.ofHours(24), 0, "country", true, "./data/geo", true),
                null);
        ClickEventRetentionCleanup disabled = new ClickEventRetentionCleanup(
                repository, properties, Clock.fixed(Instant.now(), ZoneOffset.UTC));

        disabled.purgeExpiredClickEvents();

        verifyNoInteractions(repository);
    }

    private void saveClick(Long linkId, Instant occurredAt) {
        ClickEvent click = new ClickEvent();
        click.setLinkId(linkId);
        click.setOccurredAt(occurredAt);
        click.setVisitorHash("visitor-hash");
        clicks.saveAndFlush(click);
    }
}
