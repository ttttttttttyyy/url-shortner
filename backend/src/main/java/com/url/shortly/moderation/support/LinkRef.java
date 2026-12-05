package com.url.shortly.moderation.support;

/** The only link state moderation needs; no link entity crosses the boundary. */
public record LinkRef(Long id, String shortCode) {
}
