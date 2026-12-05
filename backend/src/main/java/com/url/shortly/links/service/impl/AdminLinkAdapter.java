package com.url.shortly.links.service.impl;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

import com.url.shortly.admin.dto.AdminLinkView;
import com.url.shortly.admin.service.AdminLinkPort;
import com.url.shortly.admin.service.AdminService.AdminLinkData;
import com.url.shortly.admin.support.AdminPaging;
import com.url.shortly.links.entity.Link;
import com.url.shortly.shared.domain.LinkStatus;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.shared.error.exceptions.AdminResourceNotFoundException;
import com.url.shortly.shared.error.exceptions.InvalidAdminActionException;

import java.time.Instant;

/** Implements the admin link port with links' own persistence model. */
@Service
public class AdminLinkAdapter implements AdminLinkPort {

    private final LinkRepository links;

    public AdminLinkAdapter(LinkRepository links) {
        this.links = links;
    }

    @Override
    public AdminLinkData list(int page, int size, LinkStatus status) {
        Page<Link> result = status == null
                ? links.findAll(AdminPaging.request(page, size))
                : links.findByStatus(status, AdminPaging.request(page, size));
        return new AdminLinkData(
                result.getContent().stream()
                        .map(l -> new AdminLinkView(l.getId(), l.getShortCode(), l.getOwnerId(),
                                l.getUrl(), l.getStatus(), l.getExpiresAt(), l.getCreatedAt()))
                        .toList(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public LinkStatus setStatus(Long linkId, LinkStatus status) {
        Link link = links.findById(linkId)
                .orElseThrow(() -> new AdminResourceNotFoundException("Link"));
        // A soft-deleted link cannot be moderated back into the dashboard:
        // FR-03 still treats deletedAt as authoritative while the dashboard
        // filters on status only.
        if (link.getDeletedAt() != null) {
            throw new InvalidAdminActionException("Soft-deleted links cannot be moderated");
        }
        LinkStatus previous = link.getStatus();
        link.setStatus(status);
        links.saveAndFlush(link);
        return previous;
    }

    @Override
    public long count() {
        return links.count();
    }

    @Override
    public long countByStatus(LinkStatus status) {
        return links.countByStatus(status);
    }

    @Override
    public long countExpiredActive(Instant now) {
        return links.countByExpiresAtNotNullAndExpiresAtLessThanAndStatus(now, LinkStatus.ACTIVE);
    }
}
