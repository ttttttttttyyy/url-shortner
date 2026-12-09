package com.url.shortly.identity.service;

import com.url.shortly.identity.support.EmailMessage;

/** Mail delivery seam; tests and local runs replace the Resend adapter. */
public interface EmailSender {

    void send(EmailMessage message);
}
