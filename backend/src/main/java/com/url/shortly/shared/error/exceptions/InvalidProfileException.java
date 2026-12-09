package com.url.shortly.shared.error.exceptions;

/** Profile update violates an account rule. Maps to {@code 400 Bad Request}. */
public class InvalidProfileException extends RuntimeException {

    public InvalidProfileException(String message) {
        super(message);
    }
}
