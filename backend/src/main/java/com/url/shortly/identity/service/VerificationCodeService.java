package com.url.shortly.identity.service;

import com.url.shortly.identity.support.VerificationPurpose;

/** Issues, replaces and checks the one-time codes used by FR-05 flows. */
public interface VerificationCodeService {

    /** Invalidates any outstanding code for this flow, then sends a new one. */
    void issueAndSend(Long userId, String email, VerificationPurpose purpose);

    /**
     * Consumes a matching code for this account and flow.
     *
     * @throws com.url.shortly.shared.error.exceptions.InvalidVerificationCodeException
     *         when the code is wrong, expired, exhausted or missing
     */
    void verify(Long userId, VerificationPurpose purpose, String code);

    /** True while the most recent code was issued too recently to resend. */
    boolean withinCooldown(Long userId, VerificationPurpose purpose);
}
