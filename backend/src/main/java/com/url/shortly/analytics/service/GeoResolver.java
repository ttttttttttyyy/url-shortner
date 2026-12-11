package com.url.shortly.analytics.service;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Seam for resolving a country from the redirect request.
 *
 * <p>The default implementation resolves against the locally installed
 * DB-IP Country Lite MMDB (see {@code MmdbGeoResolver}) and returns
 * {@code null} whenever no usable database is loaded or the address has no
 * known country — FR-10 breakdowns omit the country dimension in that case,
 * as the SoW requires. Implementations must return an ISO-3166 alpha-2 code
 * (case is normalized at recording) and must never throw into the redirect
 * path.
 */
public interface GeoResolver {

    String countryFor(HttpServletRequest request);
}
