package com.url.shortly.ads.support;

import org.springframework.http.ResponseEntity;

/**
 * Renders the FR-14 interstitial page. Kept as a seam so callers depend on
 * {@code ads.support} rather than the page implementation.
 */
public interface AdInterstitialPageRenderer {

    ResponseEntity<String> render(AdTarget target, String continueToken);
}
