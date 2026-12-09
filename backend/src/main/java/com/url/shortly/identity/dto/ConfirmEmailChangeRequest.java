package com.url.shortly.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Code that confirms the pending address on the authenticated account. */
public record ConfirmEmailChangeRequest(
        @NotBlank @Pattern(regexp = "\\d{6}") String code) {
}
