package com.url.shortly.shared.error;

/** QR rendering failed. Maps to 500 with a generic, correlated error. */
public class QrCodeGenerationException extends RuntimeException {

    public QrCodeGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}
