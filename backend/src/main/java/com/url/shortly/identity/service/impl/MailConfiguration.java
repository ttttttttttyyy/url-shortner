package com.url.shortly.identity.service.impl;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.url.shortly.identity.service.EmailSender;
import com.url.shortly.shared.config.MailProperties;

/** Selects the real Resend adapter only when an API key was supplied. */
@Configuration
public class MailConfiguration {

    @Bean
    EmailSender emailSender(MailProperties properties) {
        if (properties.resend() != null && properties.resend().configured()) {
            return new ResendEmailSender(properties);
        }
        return new LocalEmailSender();
    }
}
