package com.url.shortly.DTO;

import com.url.shortly.Entities.LinkStatus;

import jakarta.validation.constraints.NotNull;

/** Admin request to block or restore a link. */
public record ModerateLinkRequest(@NotNull LinkStatus status) {
}
