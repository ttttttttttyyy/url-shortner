package com.url.shortly.identity.support;

import com.url.shortly.identity.dto.UserProfile;

/**
 * Internal result of a successful authentication.
 *
 * @param refreshToken raw opaque token; only the controller may place it in a
 *                     cookie and it is never logged
 */
public record AuthResult(
        String accessToken,
        String refreshToken,
        long expiresInSeconds,
        UserProfile user) {
}
