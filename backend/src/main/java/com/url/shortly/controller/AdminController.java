package com.url.shortly.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.DTO.AdminLinkView;
import com.url.shortly.DTO.AdminPageResponse;
import com.url.shortly.DTO.AdminReportView;
import com.url.shortly.DTO.AdminUserView;
import com.url.shortly.DTO.CallerResolver;
import com.url.shortly.DTO.ModerateLinkRequest;
import com.url.shortly.DTO.PlatformMetricsResponse;
import com.url.shortly.DTO.ResolveReportRequest;
import com.url.shortly.DTO.SetUserStatusRequest;
import com.url.shortly.Entities.LinkStatus;
import com.url.shortly.enums.ReportStatus;
import com.url.shortly.service.AdminService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;

/**
 * FR-16 admin API. Every route is restricted to ROLE_ADMIN by the security
 * filter chain before this controller is reached.
 */
@RestController
@RequestMapping("/api/v1/admin")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "403", description = "Administrator role required")
})
public class AdminController {

    private final AdminService admin;
    private final CallerResolver callerResolver;

    public AdminController(AdminService admin, CallerResolver callerResolver) {
        this.admin = admin;
        this.callerResolver = callerResolver;
    }

    @Operation(summary = "List accounts")
    @GetMapping("/users")
    public ResponseEntity<AdminPageResponse<AdminUserView>> users(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        AdminService.AdminUserData data = admin.listUsers(page, size);
        return page(AdminPageResponse.of(
                data.users(), data.total(), data.pages(), page, size, AdminUserView::from));
    }

    @Operation(summary = "Enable or disable an account")
    @PatchMapping("/users/{userId}/status")
    public ResponseEntity<AdminPageResponse<AdminUserView>> setUserStatus(
            @PathVariable Long userId, @Valid @RequestBody SetUserStatusRequest request) {
        AdminService.AdminUserData data = admin.setUserStatus(userId, request.status());
        return page(AdminPageResponse.of(
                data.users(), data.total(), data.pages(), 0, 20, AdminUserView::from));
    }

    @Operation(summary = "List all links")
    @GetMapping("/links")
    public ResponseEntity<AdminPageResponse<AdminLinkView>> links(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "status", required = false) LinkStatus status) {
        AdminService.AdminLinkData data = admin.listLinks(page, size, status);
        return page(AdminPageResponse.of(
                data.links(), data.total(), data.pages(), page, size, AdminLinkView::from));
    }

    @Operation(summary = "Block or restore a link")
    @PatchMapping("/links/{linkId}/status")
    public ResponseEntity<AdminPageResponse<AdminLinkView>> moderateLink(
            @PathVariable Long linkId, @Valid @RequestBody ModerateLinkRequest request) {
        AdminService.AdminLinkData data = admin.moderateLink(linkId, request.status());
        return page(AdminPageResponse.of(
                data.links(), data.total(), data.pages(), 0, 20, AdminLinkView::from));
    }

    @Operation(summary = "List abuse reports")
    @GetMapping("/reports")
    public ResponseEntity<AdminPageResponse<AdminReportView>> reports(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "status", required = false) ReportStatus status) {
        AdminService.AdminReportData data = admin.listReports(page, size, status);
        return page(AdminPageResponse.of(
                data.reports(), data.total(), data.pages(), page, size, AdminReportView::from));
    }

    @Operation(summary = "Resolve or dismiss a report")
    @PatchMapping("/reports/{reportId}/status")
    public ResponseEntity<AdminPageResponse<AdminReportView>> resolveReport(
            @PathVariable Long reportId, @Valid @RequestBody ResolveReportRequest request) {
        Long actorId = callerResolver.requireUser().id();
        AdminService.AdminReportData data =
                admin.resolveReport(reportId, request.status(), actorId);
        return page(AdminPageResponse.of(
                data.reports(), data.total(), data.pages(), 0, 20, AdminReportView::from));
    }

    @Operation(summary = "Platform statistics")
    @GetMapping("/metrics")
    public ResponseEntity<PlatformMetricsResponse> metrics() {
        return page(PlatformMetricsResponse.from(admin.metrics()));
    }

    private static <T> ResponseEntity<T> page(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
