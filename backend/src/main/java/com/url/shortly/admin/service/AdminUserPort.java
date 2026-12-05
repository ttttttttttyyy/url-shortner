package com.url.shortly.admin.service;

import com.url.shortly.shared.domain.UserStatus;

/** Consumer-owned seam for reading and changing accounts in FR-16. */
public interface AdminUserPort {

    AdminService.AdminUserData list(int page, int size);

    /** @return the previous status, for the audit trail. */
    UserStatus setStatus(Long userId, UserStatus status);

    long count();

    long countByStatus(UserStatus status);
}
