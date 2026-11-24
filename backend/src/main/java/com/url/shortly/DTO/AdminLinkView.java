package com.url.shortly.DTO;

import java.time.Instant;

import com.url.shortly.Entities.Link;
import com.url.shortly.Entities.LinkStatus;

/** Admin projection of a link across all owners. */
public record AdminLinkView(Long id, String shortCode, Long ownerId,
                            String destinationUrl, LinkStatus status,
                            Instant expiresAt, Instant createdAt) {

    public static AdminLinkView from(Link link) {
        return new AdminLinkView(
                link.getId(), link.getShortCode(), link.getOwnerId(), link.getUrl(),
                link.getStatus(), link.getExpiresAt(), link.getCreatedAt());
    }
}
