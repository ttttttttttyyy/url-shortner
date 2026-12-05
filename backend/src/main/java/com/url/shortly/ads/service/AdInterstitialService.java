package com.url.shortly.ads.service;

import com.url.shortly.ads.support.AdTarget;

/** FR-14: eligibility and continue-token handling for the ad interstitial. */
public interface AdInterstitialService {

    /** True when this link must show an ad page before redirecting. */
    boolean requiresInterstitial(AdTarget target);

    /** Short-lived token issued when the interstitial page is rendered. */
    String issueContinueToken(AdTarget target);

    /** True only for an unexpired token bound to this exact link. */
    boolean continueTokenValid(String token, AdTarget target);
}
