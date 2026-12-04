package com.url.shortly.moderation;

import com.url.shortly.moderation.ReportStatus;

import jakarta.validation.constraints.NotNull;

/** Admin decision on an abuse report. */
public record ResolveReportRequest(@NotNull ReportStatus status) {
}
