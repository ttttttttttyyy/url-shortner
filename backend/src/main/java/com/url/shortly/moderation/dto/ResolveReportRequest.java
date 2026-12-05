package com.url.shortly.moderation.dto;

import com.url.shortly.moderation.enums.ReportStatus;

import jakarta.validation.constraints.NotNull;

/** Admin decision on an abuse report. */
public record ResolveReportRequest(@NotNull ReportStatus status) {
}
