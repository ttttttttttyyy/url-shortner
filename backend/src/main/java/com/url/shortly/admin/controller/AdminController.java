package com.url.shortly.admin.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.admin.dto.AdminLinkView;
import com.url.shortly.admin.dto.AdminPageResponse;
import com.url.shortly.audit.dto.AuditEventView;
import com.url.shortly.admin.dto.AdminReportView;
import com.url.shortly.admin.dto.AdminUserView;
import com.url.shortly.shared.security.CallerResolver;
import com.url.shortly.moderation.dto.ModerateLinkRequest;
import com.url.shortly.admin.dto.PlatformMetricsResponse;
import com.url.shortly.moderation.dto.ResolveReportRequest;
import com.url.shortly.admin.dto.SetUserStatusRequest;
import com.url.shortly.links.entity.LinkStatus;
import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.moderation.enums.ReportStatus;
import com.url.shortly.admin.service.AdminService;
import com.url.shortly.audit.service.AuditService;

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
    private final AuditService audit;
    private final CallerResolver callerResolver;

    public AdminController(AdminService admin, AuditService audit,
                           CallerResolver callerResolver) {
        this.admin = admin;
        this.audit = audit;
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
        Long actorId = callerResolver.requireUser().id();
        AdminService.AdminUserData data = admin.setUserStatus(userId, request.status(), actorId);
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
        Long actorId = callerResolver.requireUser().id();
        AdminService.AdminLinkData data = admin.moderateLink(linkId, request.status(), actorId);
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

    @Operation(summary = "Search the audit history",
            description = "Append-only actor/action/timestamp records of sensitive changes.")
    @GetMapping("/audit")
    public ResponseEntity<AdminPageResponse<AuditEventView>> audit(
            @RequestParam(name = "action", required = false) AuditAction action,
            @RequestParam(name = "targetType", required = false) String targetType,
            @RequestParam(name = "actorId", required = false) Long actorId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {

        var result = audit.search(action, targetType, actorId, page, size);
        return page(AdminPageResponse.of(
                result.getContent(), result.getTotalElements(), result.getTotalPages(),
                page, size, AuditEventView::from));
    }

    private static <T> ResponseEntity<T> page(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
