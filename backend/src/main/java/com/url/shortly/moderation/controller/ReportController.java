package com.url.shortly.moderation.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.moderation.dto.ReportSubmissionRequest;
import com.url.shortly.moderation.dto.ReportSubmissionResponse;
import com.url.shortly.shared.ratelimit.RateLimitScope;
import com.url.shortly.shared.ratelimit.RateLimited;
import com.url.shortly.moderation.service.ReportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** FR-17: public report intake; no account required. */
@RestController
@RequestMapping("/api/v1/links/{shortCode}/reports")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @Operation(summary = "Report a short link",
            description = "Anonymous or authenticated visitors can report a suspicious link.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Report stored"),
            @ApiResponse(responseCode = "200", description = "Already reported recently"),
            @ApiResponse(responseCode = "400", description = "Malformed body"),
            @ApiResponse(responseCode = "404", description = "Unknown short code"),
            @ApiResponse(responseCode = "422", description = "Invalid report content"),
            @ApiResponse(responseCode = "429", description = "Report rate limit exceeded")
    })
    @RateLimited(RateLimitScope.LINK_REPORT)
    @PostMapping
    public ResponseEntity<ReportSubmissionResponse> submit(
            @PathVariable String shortCode,
            @Valid @RequestBody ReportSubmissionRequest request,
            HttpServletRequest httpRequest) {

        ReportService.SubmissionResult result = reports.submit(
                shortCode,
                new ReportService.ReportSubmission(request.reason(), request.details()),
                httpRequest);
        boolean duplicate = "ALREADY_REPORTED".equals(result.status());

        return ResponseEntity.status(duplicate ? HttpStatus.OK : HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(ReportSubmissionResponse.from(result));
    }
}
