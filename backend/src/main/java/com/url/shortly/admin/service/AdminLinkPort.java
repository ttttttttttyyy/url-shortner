package com.url.shortly.admin.service;

import java.time.Instant;

import com.url.shortly.shared.domain.LinkStatus;

/** Consumer-owned seam for reading and moderating links across all owners. */
public interface AdminLinkPort {

    AdminService.AdminLinkData list(int page, int size, LinkStatus status);

    /** @return the previous status, for the audit trail. */
    LinkStatus setStatus(Long linkId, LinkStatus status);

    long count();

    long countByStatus(LinkStatus status);

    long countExpiredActive(Instant now);
}
