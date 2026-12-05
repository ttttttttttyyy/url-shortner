package com.url.shortly.moderation.service.impl;


import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.moderation.entity.LinkReport;
import com.url.shortly.moderation.repository.LinkReportRepository;
import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.shared.domain.ReportStatus;
import com.url.shortly.shared.ratelimit.ClientIpResolver;
import com.url.shortly.audit.service.AuditService;
import com.url.shortly.moderation.service.LinkLookupPort;
import com.url.shortly.moderation.service.ReportService;
import com.url.shortly.moderation.support.LinkRef;
import com.url.shortly.shared.error.exceptions.InvalidReportException;
import com.url.shortly.shared.error.exceptions.LinkNotFoundException;

import jakarta.servlet.http.HttpServletRequest;

/** FR-17: rate-limited, privacy-preserving report intake. */
@Service
public class ReportServiceImpl implements ReportService {

    private static final Set<String> REASONS = Set.of(
            "spam", "phishing", "malware", "abuse", "inappropriate", "other");
    private static final Duration DUPLICATE_WINDOW = Duration.ofHours(24);

    private final LinkLookupPort links;
    private final LinkReportRepository reports;
    private final ClientIpResolver clientIpResolver;
    private final AuditService audit;
    private final Clock clock;

    public ReportServiceImpl(LinkLookupPort links,
                            LinkReportRepository reports,
                            ClientIpResolver clientIpResolver,
                            AuditService audit,
                            Clock clock) {
        this.links = links;
        this.reports = reports;
        this.clientIpResolver = clientIpResolver;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public SubmissionResult submit(String shortCode, ReportSubmission submission,
                                   HttpServletRequest request) {
        LinkRef link = links.findByShortCode(shortCode).orElseThrow(LinkNotFoundException::new);

        String reason = submission.reason() == null
                ? null : submission.reason().trim().toLowerCase();
        if (reason == null || !REASONS.contains(reason)) {
            throw new InvalidReportException("Unknown report reason");
        }
        String details = submission.details() == null
                ? null : submission.details().trim();
        if (details != null && details.length() > 1000) {
            throw new InvalidReportException("Details must be at most 1000 characters");
        }

        String reporterHash = clientIpResolver.key(request);
        Instant cutoff = clock.instant().minus(DUPLICATE_WINDOW);
        // Indexed by (status, created_at) and (link_id); no full-table scan.
        if (reports.existsByLinkIdAndReporterHashAndCreatedAtAfter(
                link.id(), reporterHash, cutoff)) {
            // Idempotent for the reporter: no new row, but a calm 200 response.
            return new SubmissionResult(null, "ALREADY_REPORTED");
        }

        LinkReport report = new LinkReport();
        report.setLinkId(link.id());
        report.setReason(reason);
        report.setDetails(details);
        report.setReporterHash(reporterHash);
        report.setStatus(ReportStatus.OPEN);
        report.setCreatedAt(clock.instant());
        LinkReport saved = reports.saveAndFlush(report);
        // Anonymous intake: no actor id, and the reporter hash is never an actor.
        // Keep targetType aligned with AdminServiceImpl's REPORT_RESOLVED.
        audit.record(AuditAction.REPORT_SUBMITTED, null, "REPORT", saved.getId(), reason);

        return new SubmissionResult(saved.getId(), ReportStatus.OPEN.name());
    }
}
