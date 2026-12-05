package com.url.shortly.analytics.service;

import com.url.shortly.analytics.support.LinkAdvancedAnalytics;

/** Paid-only breakdowns over recorded click dimensions. */
public interface AdvancedAnalyticsService {

    LinkAdvancedAnalytics analytics(Long linkId, int days);
}
