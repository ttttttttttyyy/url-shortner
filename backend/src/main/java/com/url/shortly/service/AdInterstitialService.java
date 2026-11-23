package com.url.shortly.service;

import com.url.shortly.Entities.Link;

/** FR-14: eligibility and continue-token handling for the ad interstitial. */
public interface AdInterstitialService {

    /** True when this link must show an ad page before redirecting. */
    boolean requiresInterstitial(Link link);

    /** Short-lived token issued when the interstitial page is rendered. */
    String issueContinueToken(Link link);

    /** True only for an unexpired token bound to this exact link. */
    boolean continueTokenValid(String token, Link link);
}
