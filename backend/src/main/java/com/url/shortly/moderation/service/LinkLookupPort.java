package com.url.shortly.moderation.service;

import java.util.Optional;

import com.url.shortly.moderation.support.LinkRef;

/** Consumer-owned seam for resolving a short code at report intake. */
public interface LinkLookupPort {

    Optional<LinkRef> findByShortCode(String shortCode);
}
