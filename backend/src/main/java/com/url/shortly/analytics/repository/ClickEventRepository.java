package com.url.shortly.analytics.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.url.shortly.analytics.entity.ClickEvent;

public interface ClickEventRepository extends JpaRepository<ClickEvent, Long> {

    /** Events in the reporting range, oldest first for unique-visit counting. */
    List<ClickEvent> findByLinkIdAndOccurredAtGreaterThanEqualOrderByOccurredAtAsc(
            Long linkId, Instant since);

    long countByLinkId(Long linkId);

    long countByOccurredAtGreaterThan(Instant since);

    /** Retention purge: deletes every event older than the cutoff. */
    @Modifying
    @Query("delete from ClickEvent c where c.occurredAt < :cutoff")
    int deleteByOccurredAtBefore(@Param("cutoff") Instant cutoff);
}
