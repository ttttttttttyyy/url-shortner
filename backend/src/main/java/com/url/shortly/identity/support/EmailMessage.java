package com.url.shortly.identity.support;

import java.util.Map;

/**
 * Provider-agnostic mail command. The Resend adapter is the only place that
 * knows how a message is serialized for the API.
 *
 * @param variables template variables; the code is always sent as
 *                  {@code verfication_number}, exactly as the published
 *                  template declares it
 */
public record EmailMessage(String to, String templateId, Map<String, String> variables) {

    public static final String CODE_VARIABLE = "verfication_number";

    public static EmailMessage verificationCode(String to, String templateId, String code) {
        return new EmailMessage(to, templateId, Map.of(CODE_VARIABLE, code));
    }
}
