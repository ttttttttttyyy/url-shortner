package com.url.shortly.shared.error.exceptions;

/** An admin targeted a user/link/report that does not exist. Maps to 404. */
public class AdminResourceNotFoundException extends RuntimeException {

    public AdminResourceNotFoundException(String resource) {
        super(resource + " not found.");
    }
}
