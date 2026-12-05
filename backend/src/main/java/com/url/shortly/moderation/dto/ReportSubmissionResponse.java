package com.url.shortly.moderation.dto;


import com.url.shortly.moderation.service.ReportService.SubmissionResult;

/** Receipt for a submitted report; never echoes reporter identity. */
public record ReportSubmissionResponse(Long reportId, String status) {

    public static ReportSubmissionResponse from(SubmissionResult result) {
        return new ReportSubmissionResponse(result.reportId(), result.status());
    }
}
