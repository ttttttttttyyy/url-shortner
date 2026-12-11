package com.url.shortly.analytics.service.impl;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.maxmind.db.Reader;
import com.url.shortly.analytics.service.GeoResolver;
import com.url.shortly.analytics.support.CountryLookup;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves the visitor's country from the locally installed DB-IP MMDB.
 *
 * <p>The address comes from {@link HttpServletRequest#getRemoteAddr()},
 * which Tomcat's trusted-proxy support has already rewritten to the real
 * client address — forwarding headers are never parsed here. Only IP
 * literals are accepted, so a hostname-shaped value can never trigger a DNS
 * lookup. Private/loopback addresses, missing databases, and every lookup
 * failure degrade to {@code null}, preserving the behavior of an omitted
 * country dimension. The raw address is used only for this lookup
 * and is never stored or logged.
 */
@Component
public class MmdbGeoResolver implements GeoResolver {

    private static final Logger log = LoggerFactory.getLogger(MmdbGeoResolver.class);

    private final GeoDatabaseManager databases;

    public MmdbGeoResolver(GeoDatabaseManager databases) {
        this.databases = databases;
    }

    @Override
    public String countryFor(HttpServletRequest request) {
        Reader reader = databases.currentReader();
        if (reader == null || request == null) {
            return null;
        }
        InetAddress address = parseIpLiteral(request.getRemoteAddr());
        if (address == null
                || address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()) {
            return null;
        }
        try {
            CountryLookup result = reader.get(address, CountryLookup.class);
            return result == null || result.getCountry() == null
                    ? null
                    : normalize(result.getCountry().getIsoCode());
        } catch (IOException | RuntimeException ex) {
            log.debug("Geo lookup failed: {}", ex.toString());
            return null;
        }
    }

    /**
     * Parses an IPv4 dotted-decimal or IPv6 literal without any DNS lookup.
     * Anything hostname-shaped (no colon, not dotted-decimal digits) is
     * rejected before {@link InetAddress} ever sees it.
     */
    static InetAddress parseIpLiteral(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String candidate = value.trim();
        if (candidate.contains(":")) {
            // IPv6 literal: hex digits, colons and embedded IPv4 dots only.
            // A colon also means this can never be treated as a hostname.
            if (!candidate.matches("[0-9A-Fa-f:.]+")) {
                return null;
            }
            try {
                return InetAddress.getByName(candidate);
            } catch (UnknownHostException ex) {
                return null;
            }
        }
        String[] parts = candidate.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit)) {
                return null;
            }
            int octet = Integer.parseInt(part);
            if (octet > 255) {
                return null;
            }
            bytes[i] = (byte) octet;
        }
        try {
            return InetAddress.getByAddress(bytes);
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    /**
     * Maps provider codes to the stored contract, dropping the synthetic
     * {@code XX} (unknown) and {@code T1} (Tor) codes. Final ISO shape
     * validation also happens in {@code ClickAnalyticsServiceImpl}.
     */
    static String normalize(String code) {
        if (code == null) {
            return null;
        }
        String trimmed = code.trim().toUpperCase(Locale.ROOT);
        if (trimmed.equals("XX") || trimmed.equals("T1")) {
            return null;
        }
        return trimmed.matches("[A-Z]{2}") ? trimmed : null;
    }
}
