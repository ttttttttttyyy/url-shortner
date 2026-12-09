package com.url.shortly.identity.dto;

import java.time.Instant;

import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.shared.domain.UserRole;

/**
 * Safe account projection. Never includes password material or session data.
 *
 * @param pendingEmail new address awaiting verification, or {@code null}
 */
public record UserProfile(
        Long id,
        String email,
        String pendingEmail,
        String displayName,
        UserRole role,
        PlanTier planTier,
        boolean emailVerified,
        Instant createdAt) {

    public static UserProfile from(AppUser user, PlanTier tier) {
        return new UserProfile(
                user.getId(),
                user.getEmail(),
                user.getPendingEmail(),
                user.getDisplayName(),
                user.getRole(),
                tier,
                user.getEmailVerifiedAt() != null,
                user.getCreatedAt());
    }
}
