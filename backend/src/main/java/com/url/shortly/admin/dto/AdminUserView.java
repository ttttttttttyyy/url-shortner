package com.url.shortly.admin.dto;

import java.time.Instant;

import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.shared.domain.UserRole;
import com.url.shortly.shared.domain.UserStatus;

/** Safe admin projection of a user; never includes password material. */
public record AdminUserView(Long id, String email, String displayName,
                            UserRole role, UserStatus status, Instant createdAt) {

    public static AdminUserView from(AppUser user) {
        return new AdminUserView(
                user.getId(), user.getEmail(), user.getDisplayName(),
                user.getRole(), user.getStatus(), user.getCreatedAt());
    }
}
