package com.url.shortly.analytics.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.url.shortly.analytics.service.GeoDatabaseDownloader;
import com.url.shortly.shared.config.AppProperties;

import jakarta.servlet.http.HttpServletRequest;

/**
 * FR-10 geo database lifecycle: missing, stale, current, corrupt, and
 * failed downloads. The fixture database resolves 2.125.160.216 to GB.
 */
@ExtendWith(MockitoExtension.class)
class GeoDatabaseManagerTest {

    private static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");
    private static final YearMonth CURRENT = YearMonth.of(2026, 12);
    private static final String FIXTURE_IP = "2.125.160.216";

    @TempDir
    private Path tempDir;

    @Mock
    private GeoDatabaseDownloader downloader;

    private GeoDatabaseManager manager;

    @BeforeEach
    void setUp() throws Exception {
        manager = manager(true);
    }

    @AfterEach
    void tearDown() {
        manager.close();
    }

    @Test
    @DisplayName("Auto-update disabled: no download, no database")
    void autoUpdateDisabledDownloadsNothing() throws Exception {
        GeoDatabaseManager disabled = manager(false);
        try {
            disabled.ensureInstalled();

            assertThat(disabled.currentReader()).isNull();
            assertThat(disabled.currentRelease()).isNull();
            verify(downloader, never()).download(any(), any());
        } finally {
            disabled.close();
        }
    }

    @Test
    @DisplayName("Missing database is downloaded, verified, and installed")
    void installsMissingDatabase() throws Exception {
        stubFixtureDownload();

        manager.ensureInstalled();

        assertThat(manager.currentReader()).isNotNull();
        assertThat(manager.currentRelease()).isEqualTo(CURRENT);
        assertThat(tempDir.resolve("dbip-country-lite-2026-12.mmdb")).isRegularFile();
        assertThat(resolverCountry(FIXTURE_IP)).isEqualTo("GB");
    }

    @Test
    @DisplayName("Current release already loaded: download is not attempted")
    void currentReleaseSkipsDownload() throws Exception {
        placeFixture(CURRENT);
        manager.loadExisting();
        assertThat(manager.currentRelease()).isEqualTo(CURRENT);

        manager.ensureInstalled();

        verify(downloader, never()).download(any(), any());
    }

    @Test
    @DisplayName("Stale release is refreshed and the old file retained as fallback")
    void staleReleaseIsRefreshed() throws Exception {
        YearMonth stale = CURRENT.minusMonths(1);
        placeFixture(stale);
        manager.loadExisting();
        assertThat(manager.currentRelease()).isEqualTo(stale);
        stubFixtureDownload();

        manager.ensureInstalled();

        assertThat(manager.currentRelease()).isEqualTo(CURRENT);
        assertThat(tempDir.resolve("dbip-country-lite-2026-12.mmdb")).isRegularFile();
        assertThat(tempDir.resolve("dbip-country-lite-2026-11.mmdb")).isRegularFile();
    }

    @Test
    @DisplayName("Failed download keeps serving the previous database")
    void failedDownloadKeepsPreviousDatabase() throws Exception {
        YearMonth stale = CURRENT.minusMonths(1);
        placeFixture(stale);
        manager.loadExisting();
        lenient().when(downloader.download(any(), any()))
                .thenThrow(new IOException("simulated 404"));

        manager.ensureInstalled();

        assertThat(manager.currentRelease()).isEqualTo(stale);
        assertThat(resolverCountry(FIXTURE_IP)).isEqualTo("GB");
        assertThat(tempDir.resolve("dbip-country-lite-2026-12.mmdb")).doesNotExist();
        assertNoStagingFilesLeft();
    }

    @Test
    @DisplayName("Corrupt download is rejected and the previous database keeps serving")
    void corruptDownloadIsRejected() throws Exception {
        YearMonth stale = CURRENT.minusMonths(1);
        placeFixture(stale);
        manager.loadExisting();
        lenient().when(downloader.download(any(), any())).thenAnswer(invocation -> {
            Path staging = invocation.getArgument(1);
            Files.writeString(staging, "this is not an MMDB database");
            return staging;
        });

        manager.ensureInstalled();

        assertThat(manager.currentRelease()).isEqualTo(stale);
        assertThat(resolverCountry(FIXTURE_IP)).isEqualTo("GB");
        assertNoStagingFilesLeft();
    }

    @Test
    @DisplayName("Corrupt installed file is replaced by a fresh download")
    void corruptInstalledFileIsReplaced() throws Exception {
        Files.writeString(tempDir.resolve("dbip-country-lite-2026-12.mmdb"), "garbage");
        manager.loadExisting();
        assertThat(manager.currentReader()).isNull();
        stubFixtureDownload();

        manager.ensureInstalled();

        assertThat(manager.currentRelease()).isEqualTo(CURRENT);
        assertThat(resolverCountry(FIXTURE_IP)).isEqualTo("GB");
    }

    @Test
    @DisplayName("Second check in the same month does not download again")
    void secondCheckIsNoOp() throws Exception {
        stubFixtureDownload();
        manager.ensureInstalled();

        manager.ensureInstalled();

        verify(downloader).download(any(), any());
    }

    @Test
    @DisplayName("Future-dated file (clock skew) is kept without downloading")
    void futureDatedFileIsKept() throws Exception {
        YearMonth future = CURRENT.plusMonths(1);
        placeFixture(future);
        manager.loadExisting();

        manager.ensureInstalled();

        assertThat(manager.currentRelease()).isEqualTo(future);
        verify(downloader, never()).download(any(), any());
    }

    @Test
    @DisplayName("Cleanup keeps only the two newest releases")
    void cleanupKeepsTwoNewestReleases() throws Exception {
        placeFixture(CURRENT.minusMonths(3));
        placeFixture(CURRENT.minusMonths(2));
        placeFixture(CURRENT.minusMonths(1));
        manager.loadExisting();
        stubFixtureDownload();

        manager.ensureInstalled();

        assertThat(tempDir.resolve("dbip-country-lite-2026-12.mmdb")).isRegularFile();
        assertThat(tempDir.resolve("dbip-country-lite-2026-11.mmdb")).isRegularFile();
        assertThat(tempDir.resolve("dbip-country-lite-2026-10.mmdb")).doesNotExist();
        assertThat(tempDir.resolve("dbip-country-lite-2026-09.mmdb")).doesNotExist();
    }

    @Test
    @DisplayName("Release filename parsing accepts valid dates only")
    void filenameParsing() {
        assertThat(GeoDatabaseManager.parseRelease(Path.of("dbip-country-lite-2026-12.mmdb")))
                .isEqualTo(YearMonth.of(2026, 12));
        assertThat(GeoDatabaseManager.parseRelease(Path.of("dbip-country-lite-2026-13.mmdb")))
                .isNull();
        assertThat(GeoDatabaseManager.parseRelease(Path.of("other.mmdb"))).isNull();
        assertThat(GeoDatabaseManager.fileName(YearMonth.of(2026, 1)))
                .isEqualTo("dbip-country-lite-2026-01.mmdb");
    }

    private GeoDatabaseManager manager(boolean autoUpdate) throws Exception {
        AppProperties properties = new AppProperties(null, null, null, null, null, null,
                new AppProperties.Analytics(Duration.ofHours(24), 365, "country", true,
                        tempDir.toString(), autoUpdate),
                null);
        return new GeoDatabaseManager(properties, downloader,
                Clock.fixed(NOW, ZoneOffset.UTC), InetAddress.getByName(FIXTURE_IP));
    }

    private void stubFixtureDownload() throws Exception {
        lenient().when(downloader.download(any(), any())).thenAnswer(invocation -> {
            Path staging = invocation.getArgument(1);
            copyFixtureTo(staging);
            return staging;
        });
    }

    private void placeFixture(YearMonth release) throws Exception {
        copyFixtureTo(tempDir.resolve(GeoDatabaseManager.fileName(release)));
    }

    private void copyFixtureTo(Path target) throws IOException {
        try (InputStream fixture = getClass().getResourceAsStream("/geo/dbip-country-lite-test.mmdb")) {
            assertThat(fixture).isNotNull();
            Files.copy(fixture, target);
        }
    }

    private String resolverCountry(String remoteAddr) {
        HttpServletRequest request = org.mockito.Mockito.mock(HttpServletRequest.class);
        lenient().when(request.getRemoteAddr()).thenReturn(remoteAddr);
        return new MmdbGeoResolver(manager).countryFor(request);
    }

    private void assertNoStagingFilesLeft() throws Exception {
        try (Stream<Path> entries = Files.list(tempDir)) {
            assertThat(entries.map(p -> p.getFileName().toString()))
                    .noneMatch(name -> name.contains(".tmp-"));
        }
    }
}
