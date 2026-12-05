package com.url.shortly.moderation.dto;

import com.url.shortly.links.entity.LinkStatus;

import jakarta.validation.constraints.NotNull;

/** Admin request to block or restore a link. */
public record ModerateLinkRequest(@NotNull LinkStatus status) {
}
