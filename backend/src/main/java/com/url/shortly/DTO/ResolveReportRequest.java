package com.url.shortly.DTO;

import com.url.shortly.enums.ReportStatus;

import jakarta.validation.constraints.NotNull;

/** Admin decision on an abuse report. */
public record ResolveReportRequest(@NotNull ReportStatus status) {
}
