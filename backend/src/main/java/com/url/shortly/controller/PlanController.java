package com.url.shortly.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.DTO.AccountPlanResponse;
import com.url.shortly.DTO.CallerResolver;
import com.url.shortly.service.AccountPlan;
import com.url.shortly.service.PlanService;
import com.url.shortly.service.exeptions.AccountUnavailableException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

/** FR-15: the authenticated account's effective plan. */
@RestController
@RequestMapping("/api/v1/account")
public class PlanController {

    private final PlanService planService;
    private final CallerResolver callerResolver;

    public PlanController(PlanService planService, CallerResolver callerResolver) {
        this.planService = planService;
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
}
