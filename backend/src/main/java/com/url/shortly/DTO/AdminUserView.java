package com.url.shortly.DTO;

import java.time.Instant;

import com.url.shortly.Entities.AppUser;
import com.url.shortly.enums.UserRole;
import com.url.shortly.enums.UserStatus;

/** Safe admin projection of a user; never includes password material. */
public record AdminUserView(Long id, String email, String displayName,
                            UserRole role, UserStatus status, Instant createdAt) {

    public static AdminUserView from(AppUser user) {
        return new AdminUserView(
                user.getId(), user.getEmail(), user.getDisplayName(),
                user.getRole(), user.getStatus(), user.getCreatedAt());
    }
}
