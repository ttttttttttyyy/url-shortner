package com.url.shortly.analytics.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.url.shortly.analytics.service.GeoDatabaseDownloader;
import com.url.shortly.shared.config.AppProperties;

import jakarta.servlet.http.HttpServletRequest;

/** FR-10 country resolution against the fixture database (GB network only). */
class MmdbGeoResolverTest {

    private static final String FIXTURE_IP = "2.125.160.216";

    @TempDir
    private Path tempDir;

    private GeoDatabaseManager manager;
    private MmdbGeoResolver resolver;

    @BeforeEach
    void setUp() throws Exception {
        Path installed = tempDir.resolve(
                GeoDatabaseManager.fileName(YearMonth.of(2026, 12)));
        try (InputStream fixture = getClass().getResourceAsStream("/geo/dbip-country-lite-test.mmdb")) {
            assertThat(fixture).isNotNull();
            Files.copy(fixture, installed);
        }
        GeoDatabaseDownloader downloader = (release, staging) -> {
            throw new IOException("downloads are not expected in resolver tests");
        };
        AppProperties properties = new AppProperties(null, null, null, null, null, null,
                new AppProperties.Analytics(Duration.ofHours(24), 365, "country", true,
                        tempDir.toString(), false),
                null);
        manager = new GeoDatabaseManager(properties, downloader,
                Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), ZoneOffset.UTC),
                InetAddress.getByName(FIXTURE_IP));
        manager.loadExisting();
        resolver = new MmdbGeoResolver(manager);
    }

    @AfterEach
    void tearDown() {
        manager.close();
    }

    @Test
    @DisplayName("Known fixture address resolves to its country")
    void resolvesKnownAddress() {
        assertThat(resolver.countryFor(request(FIXTURE_IP))).isEqualTo("GB");
    }

    @Test
    @DisplayName("Public address absent from the fixture resolves to null")
    void unknownAddressIsNull() {
        assertThat(resolver.countryFor(request("8.8.8.8"))).isNull();
    }

    @Test
    @DisplayName("Loopback and private addresses never resolve")
    void nonPublicAddressesAreNull() {
        assertThat(resolver.countryFor(request("127.0.0.1"))).isNull();
        assertThat(resolver.countryFor(request("::1"))).isNull();
        assertThat(resolver.countryFor(request("192.168.1.1"))).isNull();
        assertThat(resolver.countryFor(request("10.0.0.5"))).isNull();
        assertThat(resolver.countryFor(request("169.254.1.1"))).isNull();
    }

    @Test
    @DisplayName("Missing, blank, and hostname-shaped addresses are rejected without DNS")
    void malformedAddressesAreNull() {
        assertThat(resolver.countryFor(null)).isNull();
        assertThat(resolver.countryFor(request(null))).isNull();
        assertThat(resolver.countryFor(request(""))).isNull();
        assertThat(resolver.countryFor(request("unknown"))).isNull();
        assertThat(resolver.countryFor(request("example.com"))).isNull();
        assertThat(resolver.countryFor(request("999.1.1.1"))).isNull();
    }

    @Test
    @DisplayName("Literal parser accepts IPv4 and IPv6 literals only")
    void literalParsing() {
        assertThat(MmdbGeoResolver.parseIpLiteral("8.8.8.8")).isNotNull();
        assertThat(MmdbGeoResolver.parseIpLiteral("2001:4860:4860::8888")).isNotNull();
        assertThat(MmdbGeoResolver.parseIpLiteral("1.2.3")).isNull();
        assertThat(MmdbGeoResolver.parseIpLiteral("1.2.3.4.5")).isNull();
        assertThat(MmdbGeoResolver.parseIpLiteral("a.b.c.d")).isNull();
        assertThat(MmdbGeoResolver.parseIpLiteral("gg::1")).isNull();
    }

    @Test
    @DisplayName("Synthetic XX/T1 codes and malformed codes normalize to null")
    void codeNormalization() {
        assertThat(MmdbGeoResolver.normalize("us")).isEqualTo("US");
        assertThat(MmdbGeoResolver.normalize(" GB ")).isEqualTo("GB");
        assertThat(MmdbGeoResolver.normalize("XX")).isNull();
        assertThat(MmdbGeoResolver.normalize("T1")).isNull();
        assertThat(MmdbGeoResolver.normalize("USA")).isNull();
        assertThat(MmdbGeoResolver.normalize(null)).isNull();
    }

    @Test
    @DisplayName("No loaded database resolves every address to null")
    void withoutDatabaseEverythingIsNull() throws Exception {
        GeoDatabaseManager empty = new GeoDatabaseManager(
                new AppProperties(null, null, null, null, null, null,
                        new AppProperties.Analytics(Duration.ofHours(24), 365, "country", true,
                                tempDir.resolve("does-not-exist").toString(), false),
                        null),
                (release, staging) -> staging,
                Clock.systemUTC(), InetAddress.getByName(FIXTURE_IP));
        try {
            assertThat(new MmdbGeoResolver(empty).countryFor(request(FIXTURE_IP))).isNull();
        } finally {
            empty.close();
        }
    }

    private HttpServletRequest request(String remoteAddr) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        lenient().when(request.getRemoteAddr()).thenReturn(remoteAddr);
        return request;
    }
}
