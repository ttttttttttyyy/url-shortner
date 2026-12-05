package com.url.shortly.subscriptions.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.subscriptions.dto.AccountPlanResponse;
import com.url.shortly.shared.security.CallerResolver;
import com.url.shortly.subscriptions.support.AccountPlan;
import com.url.shortly.subscriptions.service.PlanQuotaService;
import com.url.shortly.subscriptions.service.PlanService;
import com.url.shortly.shared.error.exceptions.AccountUnavailableException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

/** FR-15: the authenticated account's effective plan. */
@RestController
@RequestMapping("/api/v1/account")
public class PlanController {

    private final PlanService planService;
    private final PlanQuotaService quotas;
    private final CallerResolver callerResolver;

    public PlanController(PlanService planService, PlanQuotaService quotas,
                          CallerResolver callerResolver) {
        this.planService = planService;
        this.quotas = quotas;
        this.callerResolver = callerResolver;
    }

    @Operation(summary = "Get the current plan",
            description = "Effective plan and configured entitlements for the authenticated account.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Current plan"),
            @ApiResponse(responseCode = "401", description = "Authentication required")
    })
    @GetMapping("/plan")
    public ResponseEntity<AccountPlanResponse> currentPlan() {
        var caller = callerResolver.current();
        if (caller == null || caller.userId() == null) {
            throw new AccountUnavailableException();
        }
        AccountPlan plan = planService.current(caller.userId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(AccountPlanResponse.from(plan));
    }

    @Operation(summary = "Get current link usage",
            description = "Links owned by the caller versus the plan quota; -1 means unlimited.")
    @GetMapping("/usage")
    public ResponseEntity<UsageResponse> usage() {
        var caller = authenticated();
        PlanQuotaService.QuotaStatus quota = quotas.linkQuota(caller.userId(), caller.tier());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new UsageResponse(
                        quota.used(), quota.limit(), quota.unlimited(),
                        quota.unlimited() ? -1 : Math.max(0, quota.limit() - (int) quota.used())));
    }

    private com.url.shortly.shared.security.CallerContext authenticated() {
        var caller = callerResolver.current();
        if (caller == null || caller.userId() == null) {
            throw new AccountUnavailableException();
        }
        return caller;
    }

    /** FR-19: current usage against the configured plan quota. */
    public record UsageResponse(long used, int limit, boolean unlimited, long remaining) {
    }
}
