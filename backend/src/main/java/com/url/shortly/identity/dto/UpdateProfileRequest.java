package com.url.shortly.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code PATCH /api/v1/auth/me}.
 *
 * <p>A blank or absent email leaves the address unchanged. A filled email is
 * stored as pending and must be confirmed with a code before it becomes the
 * login identity.
 */
public record UpdateProfileRequest(
        @Size(max = 80) String displayName,
        @Email @Size(max = 320) String email) {
}
