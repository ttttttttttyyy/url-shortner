package com.url.shortly.admin.dto;

import com.url.shortly.shared.domain.ReportStatus;

import jakarta.validation.constraints.NotNull;

/** Admin decision on an abuse report. */
public record ResolveReportRequest(@NotNull ReportStatus status) {
}
