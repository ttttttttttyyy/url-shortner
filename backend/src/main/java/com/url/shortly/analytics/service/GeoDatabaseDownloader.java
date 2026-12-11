package com.url.shortly.analytics.service;

import java.io.IOException;
import java.nio.file.Path;
import java.time.YearMonth;

/**
 * Downloads one monthly DB-IP Country Lite release into a staging file.
 *
 * <p>Implementations write the decompressed MMDB to the staging path and
 * throw {@link IOException} on any failure (network error, HTTP non-2xx such
 * as the early-month 404 before a release is published, corrupt gzip). The
 * staging file's parent directory must already exist. Verification of the
 * downloaded bytes is the caller's responsibility.
 */
public interface GeoDatabaseDownloader {

    Path download(YearMonth release, Path stagingFile) throws IOException;
}
