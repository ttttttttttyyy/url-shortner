package com.url.shortly.service.exeptions;

/** A PayPal API call failed or returned an unusable response. Maps to 502. */
public class PayPalException extends RuntimeException {

    public PayPalException(String message) {
        super(message);
    }

    public PayPalException(String message, Throwable cause) {
        super(message, cause);
    }
}
