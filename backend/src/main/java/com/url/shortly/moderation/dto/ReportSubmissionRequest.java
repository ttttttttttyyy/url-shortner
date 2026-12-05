package com.url.shortly.moderation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Visitor-submitted abuse report body (FR-17). */
public record ReportSubmissionRequest(
        @NotBlank @Size(max = 32) String reason,
        @Size(max = 1000) String details) {
}
