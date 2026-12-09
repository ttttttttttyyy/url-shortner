package com.url.shortly.identity.service.impl;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.Template;
import com.url.shortly.identity.service.EmailSender;
import com.url.shortly.identity.support.EmailMessage;
import com.url.shortly.shared.config.MailProperties;
import com.url.shortly.shared.error.exceptions.EmailDeliveryException;

/**
 * Resend adapter built on the official Maven SDK ({@code com.resend:resend-java}).
 *
 * <p>The published template supplies the sender and subject, so the request
 * carries only {@code to} plus {@code template.id} and its variables. No
 * {@code html}, {@code text} or {@code subject} is sent alongside a template,
 * which Resend rejects. The sole variable is {@code verfication_number}.
 */
public class ResendEmailSender implements EmailSender {

    private final MailProperties properties;
    private final Resend resend;

    public ResendEmailSender(MailProperties properties) {
        this(properties, Resend.builder().apiKey(requireConfig(properties).apiKey()).build());
    }

    /** Visible for tests that inject an SDK client pointed at a local stub. */
    ResendEmailSender(MailProperties properties, Resend resend) {
        this.properties = properties;
        this.resend = resend;
    }

    @Override
    public void send(EmailMessage message) {
        MailProperties.Resend config = requireConfig(properties);
        if (config.templateId() == null || config.templateId().isBlank()) {
            throw new EmailDeliveryException("Resend template is not configured");
        }

        Template.Builder template = Template.builder().id(message.templateId());
        message.variables().forEach(template::addVariable);

        CreateEmailOptions options = CreateEmailOptions.builder()
                .to(message.to())
                .template(template.build())
                .build();

        try {
            resend.emails().send(options);
        } catch (ResendException ex) {
            throw new EmailDeliveryException("Resend rejected the email request", ex);
        }
    }

    private static MailProperties.Resend requireConfig(MailProperties properties) {
        MailProperties.Resend config = properties == null ? null : properties.resend();
        if (config == null || !config.configured()) {
            throw new EmailDeliveryException("Resend API key is not configured");
        }
        return config;
    }
}
