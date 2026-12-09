package com.url.shortly.shared.error.exceptions;

/** The mail provider rejected or failed a delivery. Maps to {@code 502}. */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
