package com.url.shortly.identity.support;

/**
 * Isolates one-time codes by the flow that issued them. A code issued for one
 * purpose can never satisfy a different endpoint.
 */
public enum VerificationPurpose {
    EMAIL_VERIFY,
    EMAIL_CHANGE,
    PASSWORD_RESET
}
