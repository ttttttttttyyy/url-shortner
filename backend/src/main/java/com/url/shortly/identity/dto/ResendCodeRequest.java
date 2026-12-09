package com.url.shortly.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Address a fresh verification or password-reset code should be sent to. */
public record ResendCodeRequest(
        @NotBlank @Email @Size(max = 320) String email) {
}
