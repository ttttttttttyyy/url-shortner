package com.url.shortly.shared.security;

import com.url.shortly.shared.domain.PlanTier;

public record CallerContext(Long userId, PlanTier tier) {
    public static CallerContext guest() {
        return new CallerContext(null, PlanTier.GUEST);
    }
}
