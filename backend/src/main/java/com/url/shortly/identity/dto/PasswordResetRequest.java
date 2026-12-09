package com.url.shortly.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Public request for a password-reset code. Always answered generically. */
public record PasswordResetRequest(
        @NotBlank @Email @Size(max = 320) String email) {
}
