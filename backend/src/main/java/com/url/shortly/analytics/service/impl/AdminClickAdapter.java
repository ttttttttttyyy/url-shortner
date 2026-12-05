package com.url.shortly.analytics.service.impl;

import java.time.Instant;

import org.springframework.stereotype.Service;

import com.url.shortly.admin.service.AdminClickPort;
import com.url.shortly.analytics.repository.ClickEventRepository;

/** Implements the admin click-metrics port with analytics' own repository. */
@Service
public class AdminClickAdapter implements AdminClickPort {

    private final ClickEventRepository clicks;

    public AdminClickAdapter(ClickEventRepository clicks) {
        this.clicks = clicks;
    }

    @Override
    public long count() {
        return clicks.count();
    }

    @Override
    public long countSince(Instant since) {
        return clicks.countByOccurredAtGreaterThan(since);
    }
}
