package com.levi9.reddit.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResendVerificationDTO(@NotBlank @Email @Size(max = 254) String email) {
    public ResendVerificationDTO {
        email = email == null ? null : email.strip();
    }
}
