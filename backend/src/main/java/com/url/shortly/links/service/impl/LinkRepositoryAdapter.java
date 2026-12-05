package com.url.shortly.links.service.impl;

import com.url.shortly.shared.domain.LinkStatus;
import com.url.shortly.links.repository.LinkRepository;

import org.springframework.stereotype.Component;

import com.url.shortly.subscriptions.service.OwnedLinkCountPort;

/** Adapts link persistence to the quota policy's link-count port. */
@Component
public class LinkRepositoryAdapter implements OwnedLinkCountPort {

    private final LinkRepository links;

    public LinkRepositoryAdapter(LinkRepository links) {
        this.links = links;
    }

    @Override
    public long countActive(Long ownerId) {
        return links.countByOwnerIdAndStatusNot(ownerId, LinkStatus.DELETED);
    }
}
