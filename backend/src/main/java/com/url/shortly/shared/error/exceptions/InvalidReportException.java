package com.url.shortly.shared.error.exceptions;

/** The report reason/details combination was invalid. Maps to 422. */
public class InvalidReportException extends RuntimeException {

    public InvalidReportException(String message) {
        super(message);
    }
}
