package com.url.shortly.subscriptions.service;

import com.url.shortly.subscriptions.support.AccountPlan;

/** Resolves the active plan for an account (FR-15). */
public interface PlanService {

    AccountPlan current(Long userId);
}
