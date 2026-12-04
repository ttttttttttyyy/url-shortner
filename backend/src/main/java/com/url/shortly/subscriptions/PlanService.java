package com.url.shortly.subscriptions;

/** Resolves the active plan for an account (FR-15). */
public interface PlanService {

    AccountPlan current(Long userId);
}
