package com.url.shortly.links.controller;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.analytics.dto.AdvancedAnalyticsResponse;
import com.url.shortly.analytics.dto.AnalyticsResponse;
import com.url.shortly.shared.security.CallerContext;
import com.url.shortly.shared.security.CallerResolver;
import com.url.shortly.links.dto.CreateLinkRequest;
import com.url.shortly.links.dto.CreateLinkResponse;
import com.url.shortly.links.dto.LinkDashboardResponse;
import com.url.shortly.links.dto.LinkDetailResponse;
import com.url.shortly.links.dto.PasswordVerificationRequest;
import com.url.shortly.links.dto.PasswordVerificationResponse;
import com.url.shortly.links.dto.UpdateLinkRequest;
import com.url.shortly.links.entity.Link;
import com.url.shortly.links.entity.LinkStatus;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.ratelimit.RateLimitScope;
import com.url.shortly.subscriptions.service.FeatureEntitlementService;
import com.url.shortly.subscriptions.service.FeatureEntitlementService.Feature;
import com.url.shortly.shared.ratelimit.RateLimited;
import com.url.shortly.analytics.service.AdvancedAnalyticsService;
import com.url.shortly.analytics.service.ClickAnalyticsService;
import com.url.shortly.links.service.LinkPasswordService;
import com.url.shortly.links.service.LinkService;
import com.url.shortly.links.support.OwnedLinks;
import com.url.shortly.links.service.QrCodeService;
import com.url.shortly.links.support.ShortUrlBuilder;
import com.url.shortly.shared.error.exceptions.AccountUnavailableException;

import jakarta.validation.Valid;

/**
 * Link management API. Creation, dashboard, details, updates, deletion,
 * passwords, basic and advanced analytics, and QR codes.
 */
@RestController
@RequestMapping("/api/v1/links")
public class LinkApiController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_ANALYTICS_DAYS = 365;

    private final LinkService linkService;
    private final CallerResolver callerResolver;
    private final ShortUrlBuilder shortUrlBuilder;
    private final ClickAnalyticsService clickAnalytics;
    private final AdvancedAnalyticsService advancedAnalytics;
    private final LinkPasswordService linkPasswords;
    private final FeatureEntitlementService entitlements;
    private final QrCodeService qrCodes;
    private final AppProperties properties;
    private final Clock clock;

    LinkApiController(LinkService linkService, CallerResolver callerResolver,
                      ShortUrlBuilder shortUrlBuilder, ClickAnalyticsService clickAnalytics,
                      AdvancedAnalyticsService advancedAnalytics, LinkPasswordService linkPasswords,
                      FeatureEntitlementService entitlements, QrCodeService qrCodes,
                      AppProperties properties, Clock clock) {

        this.linkService = linkService;
        this.callerResolver = callerResolver;
        this.shortUrlBuilder = shortUrlBuilder;
        this.clickAnalytics = clickAnalytics;
        this.advancedAnalytics = advancedAnalytics;
        this.linkPasswords = linkPasswords;
        this.entitlements = entitlements;
        this.qrCodes = qrCodes;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Create a short link; guest or authenticated access according to rate and
     * plan rules.
     */
    @Operation(summary = "Create a short link",
            description = "Guest or authenticated access according to rate and plan rules. "
                    + "The returned Location and shortUrl point at the short URL resource.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Link created"),
            @ApiResponse(responseCode = "400", description = "Malformed or invalid body"),
            @ApiResponse(responseCode = "403", description = "Entitlement required (alias or password)"),
            @ApiResponse(responseCode = "409", description = "Requested alias already taken"),
            @ApiResponse(responseCode = "422", description = "Invalid destination URL or expiration"),
            @ApiResponse(responseCode = "429", description = "Guest or user creation rate limit exceeded"),
            @ApiResponse(responseCode = "503", description = "Short-code space exhausted")
    })
    @RateLimited(RateLimitScope.LINK_CREATION)
    @PostMapping
    public ResponseEntity<CreateLinkResponse> createLink(
            @Valid @RequestBody CreateLinkRequest request) {

        Link link = linkService.createLink(request, callerResolver.current());
        String shortUrl = shortUrlBuilder.build(link.getShortCode());

        return ResponseEntity.created(URI.create(shortUrl))
                .body(CreateLinkResponse.from(link, shortUrl));
    }

    /**
     * Dashboard data: the caller's own links plus an account-wide usage
     * summary. Ownership is taken from the authenticated principal; no client
     * supplied id can widen the result.
     */
    @Operation(summary = "List the authenticated user's links",
            description = "Newest first. The usage summary covers all non-deleted links "
                    + "owned by the caller, independently of page and status filter.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Dashboard page"),
            @ApiResponse(responseCode = "400", description = "Invalid page, size or status filter"),
            @ApiResponse(responseCode = "401", description = "Authentication required")
    })
    @GetMapping
    public ResponseEntity<LinkDashboardResponse> getLinks(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "status", required = false) LinkStatus status) {

        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page must be >= 0 and size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (status == LinkStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "deleted links are not listed; omit status to exclude them");
        }

        OwnedLinks result = linkService.listOwnedLinks(authenticatedCaller().userId(), page, size, status);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.VARY, "Authorization")
                .body(LinkDashboardResponse.from(result, page, size, shortUrlBuilder));
    }

    /** Read one owned link. */
    @Operation(summary = "Read one owned link")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Link details"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "404", description = "Link not found or not owned by caller")
    })
    @GetMapping("/{linkId}")
    public ResponseEntity<LinkDetailResponse> getLink(@PathVariable Long linkId) {
        Link link = linkService.getOwnedLink(authenticatedCaller().userId(), linkId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(LinkDetailResponse.from(
                        link, shortUrlBuilder.build(link.getShortCode()), clock.instant()));
    }

    /** Update permitted properties of an owned link. */
    @Operation(summary = "Update an owned link",
            description = "url, expiresAt, clearExpiry and active may be changed. A custom alias "
                    + "requires the paid plan (FR-08); a password requires a paid plan too.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated link details"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Alias or password requires a paid plan"),
            @ApiResponse(responseCode = "404", description = "Link not found or not owned by caller"),
            @ApiResponse(responseCode = "409", description = "Concurrent modification"),
            @ApiResponse(responseCode = "422", description = "Invalid update or destination")
    })
    @PatchMapping("/{linkId}")
    public ResponseEntity<LinkDetailResponse> updateLink(@PathVariable Long linkId,
            @RequestBody UpdateLinkRequest request) {
        Link link = linkService.updateOwnedLink(authenticatedCaller(), linkId, request);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(LinkDetailResponse.from(
                        link, shortUrlBuilder.build(link.getShortCode()), clock.instant()));
    }

    /** Soft-delete an owned link; the short code stays reserved. */
    @Operation(summary = "Delete an owned link",
            description = "Reversible soft delete: the link is hidden from the dashboard and "
                    + "redirects but its row and short code are retained.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Link deleted (idempotent)"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "404", description = "Link not found or not owned by caller")
    })
    @DeleteMapping("/{linkId}")
    public ResponseEntity<Void> deleteLink(@PathVariable Long linkId) {
        linkService.deleteOwnedLink(authenticatedCaller().userId(), linkId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Visitor password check for a protected link (FR-13). Public route: no
     * account is required. Success returns a short-lived, link-scoped token
     * that can be sent as {@code ?access=...} on the public short URL.
     */
    @Operation(summary = "Verify a link password",
            description = "Returns a short-lived token bound to this link and sets an "
                    + "HttpOnly cookie scoped to its public path.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Password accepted"),
            @ApiResponse(responseCode = "400", description = "Link has no password"),
            @ApiResponse(responseCode = "401", description = "Incorrect password"),
            @ApiResponse(responseCode = "404", description = "Unknown short code"),
            @ApiResponse(responseCode = "422", description = "Link not currently verifiable"),
            @ApiResponse(responseCode = "429", description = "Too many attempts")
    })
    @RateLimited(RateLimitScope.LINK_PASSWORD_VERIFY)
    @PostMapping("/{shortCode}/verify")
    public ResponseEntity<PasswordVerificationResponse> verifyPassword(
            @PathVariable String shortCode,
            @Valid @RequestBody PasswordVerificationRequest request) {

        LinkPasswordService.VerificationResult result =
                linkPasswords.verify(shortCode, request.password());

        ResponseCookie cookie = ResponseCookie.from("SHORTLY_LINK_ACCESS", result.token())
                .httpOnly(true)
                .secure(properties.security().auth().refreshCookieSecure())
                .path("/" + shortCode)
                .sameSite("Lax")
                .maxAge(Duration.ofSeconds(result.expiresInSeconds()))
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .cacheControl(CacheControl.noStore())
                .body(new PasswordVerificationResponse(
                        result.token(),
                        shortUrlBuilder.build(shortCode) + "?access=" + result.token(),
                        result.expiresInSeconds()));
    }

    /** Return basic analytics for a link the caller owns (FR-09). */
    @Operation(summary = "Read basic analytics for an owned link",
            description = "Click totals, estimated unique visits and daily trend. "
                    + "Advanced breakdowns are FR-10.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Basic analytics"),
            @ApiResponse(responseCode = "400", description = "Invalid reporting range"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "404", description = "Link not found or not owned by caller")
    })
    @GetMapping("/{linkId}/analytics")
    public ResponseEntity<AnalyticsResponse> getAnalytics(
            @PathVariable Long linkId,
            @RequestParam(name = "days", defaultValue = "7") int days) {

        if (days < 1 || days > maxAnalyticsDays()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "days must be between 1 and " + maxAnalyticsDays());
        }

        // Same ownership rule as details/updates; deleted links stay hidden.
        linkService.getOwnedLink(authenticatedCaller().userId(), linkId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(AnalyticsResponse.from(clickAnalytics.analytics(linkId, days)));
    }

    /** Paid-only breakdowns for an owned link (FR-10). */
    @Operation(summary = "Read advanced analytics for an owned link",
            description = "Country/device/OS/browser/referrer breakdowns. Requires the paid plan. "
                    + "Dimensions with no recorded data are omitted.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Advanced breakdowns"),
            @ApiResponse(responseCode = "400", description = "Invalid reporting range"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Paid plan required"),
            @ApiResponse(responseCode = "404", description = "Link not found or not owned by caller")
    })
    @GetMapping("/{linkId}/analytics/advanced")
    public ResponseEntity<AdvancedAnalyticsResponse> getAdvancedAnalytics(
            @PathVariable Long linkId,
            @RequestParam(name = "days", defaultValue = "7") int days) {

        if (days < 1 || days > maxAnalyticsDays()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "days must be between 1 and " + maxAnalyticsDays());
        }

        CallerContext caller = authenticatedCaller();
        if (!entitlements.allows(caller.tier(), Feature.ADVANCED_ANALYTICS)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Advanced analytics requires the paid plan");
        }
        linkService.getOwnedLink(caller.userId(), linkId);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(AdvancedAnalyticsResponse.from(advancedAnalytics.analytics(linkId, days)));
    }

    /**
     * FR-11: QR code for an owned link. The image encodes the configured short
     * URL, never the request's Host header.
     */
    @Operation(summary = "Get a QR code for an owned link",
            description = "Returns a 256x256 PNG encoding the configured short URL.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "PNG image"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "404", description = "Link not found or not owned by caller")
    })
    @GetMapping("/{linkId}/qr")
    public ResponseEntity<byte[]> getQrCode(@PathVariable Long linkId) {
        Link link = linkService.getOwnedLink(authenticatedCaller().userId(), linkId);
        String shortUrl = shortUrlBuilder.build(link.getShortCode());

        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + link.getShortCode() + ".png\"")
                .body(qrCodes.generatePng(shortUrl));
    }

    /**
     * Ownership always comes from the authenticated principal. Spring Security
     * rejects anonymous requests first; this guard also covers test/mock
     * principals that carry no account id.
     */
    /** The reporting ceiling is the configured analytics retention window. */
    private int maxAnalyticsDays() {
        AppProperties.Analytics analytics = properties.analytics();
        return analytics == null || analytics.retentionDays() <= 0
                ? MAX_ANALYTICS_DAYS
                : analytics.retentionDays();
    }

    private CallerContext authenticatedCaller() {
        CallerContext caller = callerResolver.current();
        if (caller == null || caller.userId() == null) {
            throw new AccountUnavailableException();
        }
        return caller;
    }

    private ResponseEntity<Void> notImplemented() {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}
