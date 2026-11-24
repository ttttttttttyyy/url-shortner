package com.url.shortly.service.exeptions;

/** An admin targeted a user/link/report that does not exist. Maps to 404. */
public class AdminResourceNotFoundException extends RuntimeException {

    public AdminResourceNotFoundException(String resource) {
        super(resource + " not found.");
    }
}
