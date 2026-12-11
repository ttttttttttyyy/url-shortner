package com.url.shortly.analytics.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.YearMonth;
import java.util.zip.GZIPInputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.url.shortly.analytics.service.GeoDatabaseDownloader;

/**
 * Downloads the monthly DB-IP Country Lite MMDB release over HTTPS and
 * streams it through gzip decompression into the staging file. The dated
 * URL shape lives only here, so a change at DB-IP is a one-line fix.
 */
@Component
public class RestClientGeoDatabaseDownloader implements GeoDatabaseDownloader {

    private static final Logger log = LoggerFactory.getLogger(RestClientGeoDatabaseDownloader.class);

    static final String DOWNLOAD_URL_TEMPLATE =
            "https://download.db-ip.com/free/dbip-country-lite-%04d-%02d.mmdb.gz";

    private final RestClient client;

    public RestClientGeoDatabaseDownloader(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(60));
        this.client = builder.requestFactory(requestFactory).build();
    }

    @Override
    public Path download(YearMonth release, Path stagingFile) throws IOException {
        URI uri = URI.create(DOWNLOAD_URL_TEMPLATE.formatted(
                release.getYear(), release.getMonthValue()));
        try {
            client.get()
                    .uri(uri)
                    .exchange((request, response) -> {
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new IOException("DB-IP download of " + release
                                    + " failed with HTTP " + response.getStatusCode().value());
                        }
                        try (InputStream gzip = new GZIPInputStream(response.getBody());
                             OutputStream out = Files.newOutputStream(stagingFile,
                                     StandardOpenOption.CREATE,
                                     StandardOpenOption.TRUNCATE_EXISTING,
                                     StandardOpenOption.WRITE)) {
                            gzip.transferTo(out);
                        }
                        return stagingFile;
                    });
        } catch (RestClientException ex) {
            throw new IOException("DB-IP download of " + release + " failed: " + ex.getMessage(), ex);
        }
        log.debug("Downloaded DB-IP geo database {} to {}", release, stagingFile);
        return stagingFile;
    }
}
