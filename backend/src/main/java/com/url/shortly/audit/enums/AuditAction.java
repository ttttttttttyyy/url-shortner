package com.url.shortly.audit.enums;

/** Named events recorded in the append-only audit log (FR-18). */
public enum AuditAction {
    ACCOUNT_REGISTERED,
    USER_STATUS_CHANGED,
    LINK_MODERATED,
    REPORT_SUBMITTED,
    REPORT_RESOLVED,
    SUBSCRIPTION_ACTIVATED,
    SUBSCRIPTION_CANCELED
}
