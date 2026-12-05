package com.url.shortly.ads.support;

/**
 * The link facts the interstitial needs. Keeping this a plain value lets the
 * ads feature decide eligibility and bind tokens without depending on the
 * links feature's persistence entity.
 */
public record AdTarget(Long linkId, String shortCode, boolean showAd) {
}
