package com.url.shortly.links.service.impl;

import java.util.Optional;

import org.springframework.stereotype.Service;

import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.moderation.service.LinkLookupPort;
import com.url.shortly.moderation.support.LinkRef;

/** Implements moderation's lookup port without exposing the link entity. */
@Service
public class ModerationLinkAdapter implements LinkLookupPort {

    private final LinkRepository links;

    public ModerationLinkAdapter(LinkRepository links) {
        this.links = links;
    }

    @Override
    public Optional<LinkRef> findByShortCode(String shortCode) {
        return links.findByShortCode(shortCode)
                .map(link -> new LinkRef(link.getId(), link.getShortCode()));
    }
}
