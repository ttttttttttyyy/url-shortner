package com.url.shortly.admin.dto;

import com.url.shortly.shared.domain.LinkStatus;

import jakarta.validation.constraints.NotNull;

/** Admin request to block or restore a link. */
public record ModerateLinkRequest(@NotNull LinkStatus status) {
}
