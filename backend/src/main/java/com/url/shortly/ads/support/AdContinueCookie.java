package com.url.shortly.ads.support;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.url.shortly.shared.config.AppProperties;

/** Builds the scoped continue cookie on the redirect, never on ad render. */
@Component
public class AdContinueCookie {

    public static final String COOKIE_NAME = "SHORTLY_AD_CONTINUE";

    private final AppProperties properties;

    public AdContinueCookie(AppProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie create(String token, AdTarget target, Duration ttl) {
        return ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(properties.security().auth().refreshCookieSecure())
                .path("/" + target.shortCode())
                .sameSite("Lax")
                .maxAge(ttl)
                .build();
    }
}
