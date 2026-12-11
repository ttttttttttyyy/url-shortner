package com.url.shortly.analytics.service.impl;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.maxmind.db.CHMCache;
import com.maxmind.db.Reader;
import com.url.shortly.analytics.service.GeoDatabaseDownloader;
import com.url.shortly.analytics.support.CountryLookup;
import com.url.shortly.shared.config.AppProperties;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * Owns the locally installed DB-IP Country Lite MMDB used for FR-10 country
 * analytics.
 *
 * <p>The database is a plain dated file in the configured directory
 * ({@code dbip-country-lite-YYYY-MM.mmdb}). Installation is atomic: a
 * download lands in a staging file, is verified by opening it and probing a
 * known IP, is renamed into place, and only then swaps the live reader. Any
 * failure keeps the previously installed database serving — or no database
 * at all, which the resolver treats as "no country available". Nothing in
 * this class throws to its callers.
 *
 * <p>Each application instance manages its own directory; do not point two
 * instances at a shared filesystem directory.
 */
@Component
public class GeoDatabaseManager {

    private static final Logger log = LoggerFactory.getLogger(GeoDatabaseManager.class);

    private static final Pattern RELEASE_FILE =
            Pattern.compile("dbip-country-lite-(\\d{4})-(\\d{2})\\.mmdb");

    /** Known-answer probe: Google Public DNS, US in the DB-IP Lite database. */
    static final String PROBE_IP = "8.8.8.8";

    /** How many dated releases are kept on disk (current plus one fallback). */
    private static final int RETAINED_RELEASES = 2;

    private final AppProperties properties;
    private final GeoDatabaseDownloader downloader;
    private final Clock clock;
    private final InetAddress probeAddress;

    private final AtomicBoolean updating = new AtomicBoolean(false);

    private volatile Reader currentReader;
    private volatile YearMonth currentRelease;

    @Autowired
    public GeoDatabaseManager(AppProperties properties, GeoDatabaseDownloader downloader, Clock clock) {
        this(properties, downloader, clock, probeAddress());
    }

    /** Visible for tests that probe against a stripped-down fixture database. */
    GeoDatabaseManager(AppProperties properties, GeoDatabaseDownloader downloader, Clock clock,
                       InetAddress probeAddress) {
        this.properties = properties;
        this.downloader = downloader;
        this.clock = clock;
        this.probeAddress = probeAddress;
    }

    private static InetAddress probeAddress() {
        try {
            return InetAddress.getByName(PROBE_IP);
        } catch (UnknownHostException ex) {
            throw new IllegalStateException("Probe address is not a valid IP literal", ex);
        }
    }

    @PostConstruct
    public void loadExistingAtStartup() {
        loadExisting();
    }

    @PreDestroy
    public void close() {
        Reader reader = currentReader;
        currentReader = null;
        currentRelease = null;
        closeQuietly(reader);
    }

    /** The live reader, or {@code null} when no usable database is installed. */
    public Reader currentReader() {
        return currentReader;
    }

    /** Release month of the live database, or {@code null} when none is loaded. */
    public YearMonth currentRelease() {
        return currentRelease;
    }

    /**
     * Opens the newest installed release that verifies. Never throws; leaves
     * the reader {@code null} when no usable file exists.
     */
    public void loadExisting() {
        if (currentReader != null) {
            return;
        }
        List<InstalledFile> files;
        try {
            files = scanInstalledFiles();
        } catch (IOException ex) {
            log.warn("Could not list geo database directory {}: {}", geoDir(), ex.toString());
            return;
        }
        for (InstalledFile file : files) {
            Reader reader = null;
            try {
                reader = openReader(file.path());
                probe(reader);
                currentReader = reader;
                currentRelease = file.release();
                log.info("Loaded geo database {} (release {})", file.path(), file.release());
                return;
            } catch (IOException | RuntimeException ex) {
                log.warn("Installed geo database {} is unusable: {}",
                        file.path(), ex.toString());
                closeQuietly(reader);
            }
        }
    }

    /**
     * Installs the current month's release when the loaded database is
     * missing, stale, or unreadable. A no-op when auto-update is disabled,
     * when the current release is already loaded, or when another update is
     * already running. Never throws.
     */
    public void ensureInstalled() {
        if (!autoUpdateEnabled()) {
            loadExisting();
            return;
        }
        if (!updating.compareAndSet(false, true)) {
            log.debug("Geo database update already in progress; skipping this run");
            return;
        }
        try {
            if (currentReader == null) {
                loadExisting();
            }
            YearMonth current = YearMonth.now(clock);
            if (currentRelease != null && !currentRelease.isBefore(current)) {
                return;
            }
            downloadAndInstall(current);
        } catch (RuntimeException ex) {
            log.warn("Geo database update failed; keeping release {}: {}",
                    currentRelease, ex.toString());
        } finally {
            updating.set(false);
        }
    }

    private void downloadAndInstall(YearMonth release) {
        Path dir = geoDir();
        Path staging = null;
        Reader probed = null;
        try {
            Files.createDirectories(dir);
            staging = dir.resolve(fileName(release) + ".tmp-" + UUID.randomUUID());
            downloader.download(release, staging);

            probed = openReader(staging);
            probe(probed);

            Path target = dir.resolve(fileName(release));
            moveIntoPlace(staging, target);
            staging = null;

            Reader previous = currentReader;
            currentReader = probed;
            currentRelease = release;
            probed = null;
            closeQuietly(previous);

            long size = -1;
            try {
                size = Files.size(target);
            } catch (IOException ignored) {
                // Size is log detail only.
            }
            log.info("Installed DB-IP geo database {} (release {}, {} bytes)",
                    target, release, size);
            cleanup(dir);
        } catch (IOException | RuntimeException ex) {
            log.warn("Could not install DB-IP geo database {}: {}; keeping release {}",
                    release, ex.toString(), currentRelease);
            closeQuietly(probed);
        } finally {
            if (staging != null) {
                deleteQuietly(staging);
            }
        }
    }

    private Reader openReader(Path file) throws IOException {
        return new Reader(file.toFile(), new CHMCache());
    }

    /** A downloaded/opened database is trusted only if a known IP resolves. */
    private void probe(Reader reader) throws IOException {
        CountryLookup result = reader.get(probeAddress, CountryLookup.class);
        boolean resolved = result != null
                && result.getCountry() != null
                && result.getCountry().getIsoCode() != null
                && !result.getCountry().getIsoCode().isBlank();
        if (!resolved) {
            throw new IOException("Probe lookup returned no country");
        }
    }

    private void moveIntoPlace(Path staging, Path target) throws IOException {
        try {
            Files.move(staging, target,
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Keeps the newest releases and removes staging leftovers. Warn-only. */
    private void cleanup(Path dir) {
        try {
            List<InstalledFile> files = scanInstalledFiles();
            for (int i = RETAINED_RELEASES; i < files.size(); i++) {
                deleteQuietly(files.get(i).path());
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.tmp-*")) {
                for (Path leftover : stream) {
                    deleteQuietly(leftover);
                }
            }
        } catch (IOException ex) {
            log.warn("Geo database cleanup failed in {}: {}", dir, ex.toString());
        }
    }

    private List<InstalledFile> scanInstalledFiles() throws IOException {
        Path dir = geoDir();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<InstalledFile> installed = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.mmdb")) {
            for (Path candidate : stream) {
                YearMonth release = parseRelease(candidate);
                if (release != null) {
                    installed.add(new InstalledFile(release, candidate));
                }
            }
        }
        installed.sort(Comparator.comparing(InstalledFile::release).reversed());
        return installed;
    }

    static YearMonth parseRelease(Path file) {
        Matcher matcher = RELEASE_FILE.matcher(file.getFileName().toString());
        if (!matcher.matches()) {
            return null;
        }
        try {
            return YearMonth.of(
                    Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
        } catch (DateTimeException | NumberFormatException ex) {
            return null;
        }
    }

    static String fileName(YearMonth release) {
        return "dbip-country-lite-%04d-%02d.mmdb".formatted(
                release.getYear(), release.getMonthValue());
    }

    private Path geoDir() {
        AppProperties.Analytics analytics = properties == null ? null : properties.analytics();
        String configured = analytics == null ? null : analytics.geoDbDir();
        if (configured == null || configured.isBlank()) {
            configured = "./data/geo";
        }
        return Path.of(configured);
    }

    private boolean autoUpdateEnabled() {
        AppProperties.Analytics analytics = properties == null ? null : properties.analytics();
        return analytics == null || analytics.geoAutoUpdate();
    }

    private static void closeQuietly(Reader reader) {
        if (reader == null) {
            return;
        }
        try {
            reader.close();
        } catch (IOException | RuntimeException ignored) {
            // Nothing useful to do about a failed close during shutdown/swap.
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            log.warn("Could not delete {}: {}", path, ex.toString());
        }
    }

    private record InstalledFile(YearMonth release, Path path) {
    }
}
