package com.url.shortly.identity.service.impl;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.url.shortly.identity.service.EmailSender;
import com.url.shortly.identity.support.EmailMessage;

/**
 * Used when {@code RESEND_API_KEY} is not configured. Nothing leaves the
 * process: the most recent message per address is kept in memory so a local
 * developer (or an integration test) can read the code and complete a flow.
 * The code is never logged and never persisted.
 */
public class LocalEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LocalEmailSender.class);
    private static final Map<String, String> LAST_CODES = new ConcurrentHashMap<>();

    @Override
    public void send(EmailMessage message) {
        String code = message.variables().get(EmailMessage.CODE_VARIABLE);
        if (code != null) {
            LAST_CODES.put(key(message.to()), code);
        }
        log.info("Verification email prepared for {} (template {})",
                mask(message.to()), message.templateId());
    }

    /** Latest code captured for an address, or {@code null}. */
    public static String lastCode(String email) {
        return LAST_CODES.get(key(email));
    }

    public static void clear(String email) {
        LAST_CODES.remove(key(email));
    }

    public static void clearAll() {
        LAST_CODES.clear();
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String mask(String email) {
        if (email == null || email.isBlank()) {
            return "<unknown>";
        }
        int at = email.indexOf('@');
        return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
