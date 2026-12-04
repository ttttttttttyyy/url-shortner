package com.url.shortly.moderation;

import com.url.shortly.links.LinkStatus;

import jakarta.validation.constraints.NotNull;

/** Admin request to block or restore a link. */
public record ModerateLinkRequest(@NotNull LinkStatus status) {
}
