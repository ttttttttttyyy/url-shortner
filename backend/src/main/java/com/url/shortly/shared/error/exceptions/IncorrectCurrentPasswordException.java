package com.url.shortly.shared.error.exceptions;

/**
 * The current password supplied to a password change does not match.
 * Maps to {@code 403 Forbidden}, matching the frontend's credential mapping.
 */
public class IncorrectCurrentPasswordException extends RuntimeException {

    public IncorrectCurrentPasswordException() {
        super("The current password is incorrect.");
    }
}
