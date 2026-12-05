package com.url.shortly.moderation.service;

import jakarta.servlet.http.HttpServletRequest;

/** FR-17: public submission of an abuse report for a short link. */
public interface ReportService {

    SubmissionResult submit(String shortCode, ReportSubmission submission,
                            HttpServletRequest request);

    record SubmissionResult(Long reportId, String status) {
    }

    record ReportSubmission(String reason, String details) {
    }
}
