package com.url.shortly.subscriptions.enums;

/** Lifecycle of a subscription record. Only ACTIVE can grant a paid plan. */
public enum SubscriptionStatus {
    ACTIVE,
    CANCELED,
    EXPIRED
}
