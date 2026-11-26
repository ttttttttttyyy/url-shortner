package com.url.shortly.Repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.url.shortly.Entities.LinkReport;
import com.url.shortly.enums.ReportStatus;

public interface LinkReportRepository extends JpaRepository<LinkReport, Long> {

    Page<LinkReport> findByStatus(ReportStatus status, Pageable pageable);

    long countByStatus(ReportStatus status);

    boolean existsByLinkIdAndReporterHashAndCreatedAtAfter(
            Long linkId, String reporterHash, java.time.Instant since);
}
