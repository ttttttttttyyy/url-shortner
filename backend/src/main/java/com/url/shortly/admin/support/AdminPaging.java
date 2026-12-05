package com.url.shortly.admin.support;

import org.springframework.data.domain.PageRequest;

/** Shared paging rules for the admin adapters. */
public final class AdminPaging {

    private static final int MAX_PAGE_SIZE = 100;

    private AdminPaging() {
    }

    public static PageRequest request(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));
        return PageRequest.of(safePage, safeSize,
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Order.desc("createdAt")));
    }
}
