package com.url.shortly.service.imp;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.Entities.Link;
import com.url.shortly.Entities.LinkReport;
import com.url.shortly.Repository.LinkRepository;
import com.url.shortly.Repository.LinkReportRepository;
import com.url.shortly.enums.AuditAction;
import com.url.shortly.enums.ReportStatus;
import com.url.shortly.ratelimit.ClientIpResolver;
import com.url.shortly.service.AuditService;
import com.url.shortly.service.ReportService;
import com.url.shortly.service.exeptions.InvalidReportException;
import com.url.shortly.service.exeptions.LinkNotFoundException;

import jakarta.servlet.http.HttpServletRequest;

/** FR-17: rate-limited, privacy-preserving report intake. */
@Service
public class ReportServiceImp implements ReportService {

    private static final Set<String> REASONS = Set.of(
            "spam", "phishing", "malware", "abuse", "inappropriate", "other");
    private static final Duration DUPLICATE_WINDOW = Duration.ofHours(24);

    private final LinkRepository links;
    private final LinkReportRepository reports;
    private final ClientIpResolver clientIpResolver;
    private final AuditService audit;
    private final Clock clock;

    public ReportServiceImp(LinkRepository links,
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
        Link link = links.findByShortCode(shortCode).orElseThrow(LinkNotFoundException::new);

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
        long recent = reports.findAll().stream()
                .filter(report -> report.getLinkId().equals(link.getId()))
                .filter(report -> report.getReporterHash().equals(reporterHash))
                .filter(report -> report.getCreatedAt() != null
                        && report.getCreatedAt().isAfter(cutoff))
                .count();
        if (recent > 0) {
            // Idempotent for the reporter: no new row, but a calm 200 response.
            return new SubmissionResult(null, "ALREADY_REPORTED");
        }

        LinkReport report = new LinkReport();
        report.setLinkId(link.getId());
        report.setReason(reason);
        report.setDetails(details);
        report.setReporterHash(reporterHash);
        report.setStatus(ReportStatus.OPEN);
        report.setCreatedAt(clock.instant());
        LinkReport saved = reports.saveAndFlush(report);
        // Anonymous intake: no actor id, and the reporter hash is never an actor.
        audit.record(AuditAction.REPORT_SUBMITTED, null, "LINK_REPORT", saved.getId(), reason);

        return new SubmissionResult(saved.getId(), ReportStatus.OPEN.name());
    }
}
