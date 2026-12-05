package com.url.shortly.shared.error.exceptions;

/** An administrator action is not permitted for the target's state. Maps to 400. */
public class InvalidAdminActionException extends RuntimeException {

    public InvalidAdminActionException(String message) {
        super(message);
    }
}
