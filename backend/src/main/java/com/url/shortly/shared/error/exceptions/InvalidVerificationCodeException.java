package com.url.shortly.shared.error.exceptions;

/**
 * A verification code is wrong, expired, exhausted or belongs to another flow.
 * Maps to {@code 400 Bad Request}; the detail never names which condition
 * failed, so codes cannot be probed one property at a time.
 */
public class InvalidVerificationCodeException extends RuntimeException {

    public InvalidVerificationCodeException() {
        super("The verification code is invalid or has expired.");
    }
}
