package com.url.shortly.service.exeptions;

/** The report reason/details combination was invalid. Maps to 422. */
public class InvalidReportException extends RuntimeException {

    public InvalidReportException(String message) {
        super(message);
    }
}
