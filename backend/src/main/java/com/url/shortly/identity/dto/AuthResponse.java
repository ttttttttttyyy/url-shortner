package com.url.shortly.identity.dto;

import com.url.shortly.identity.support.AuthResult;

/**
 * Response body for register, login and refresh.
 *
 * <p>The refresh token is intentionally absent: it travels only in the
 * {@code HttpOnly} cookie so JavaScript cannot read it.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserProfile user) {

    public static AuthResponse from(AuthResult result) {
        return new AuthResponse(
                result.accessToken(),
                "Bearer",
                result.expiresInSeconds(),
                result.user());
    }
}
