package com.url.shortly.admin.dto;

import java.time.Instant;

import com.url.shortly.shared.domain.UserRole;
import com.url.shortly.shared.domain.UserStatus;

/** Safe admin projection of a user; never includes password material. */
public record AdminUserView(Long id, String email, String displayName,
                            UserRole role, UserStatus status, Instant createdAt) {
}
