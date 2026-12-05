package com.url.shortly.shared.error.exceptions;

/** A link password is blank or otherwise unusable. Maps to 400. */
public class InvalidLinkPasswordException extends RuntimeException {

    public InvalidLinkPasswordException(String message) {
        super(message);
    }
}
