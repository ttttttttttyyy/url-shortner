package com.url.shortly.admin.dto;

import com.url.shortly.shared.domain.UserStatus;

import jakarta.validation.constraints.NotNull;

/** Admin request to enable or disable an account. */
public record SetUserStatusRequest(@NotNull UserStatus status) {
}
