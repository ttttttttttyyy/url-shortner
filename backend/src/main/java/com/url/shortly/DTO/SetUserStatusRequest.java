package com.url.shortly.DTO;

import com.url.shortly.enums.UserStatus;

import jakarta.validation.constraints.NotNull;

/** Admin request to enable or disable an account. */
public record SetUserStatusRequest(@NotNull UserStatus status) {
}
