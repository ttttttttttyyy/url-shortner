package com.url.shortly.ads.support;

import java.time.Duration;

/**
 * Effective ad timing for one provider. The wait gates the Continue action;
 * the TTL scopes the cookie and the continue token after the user acts.
 */
public record AdProviderPolicy(int waitSeconds, Duration continueTokenTtl) {
}
