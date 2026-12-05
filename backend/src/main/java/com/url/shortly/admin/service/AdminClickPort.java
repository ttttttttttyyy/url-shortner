package com.url.shortly.admin.service;

import java.time.Instant;

/** Consumer-owned seam for platform-wide click metrics. */
public interface AdminClickPort {

    long count();

    long countSince(Instant since);
}
