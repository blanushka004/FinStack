package com.finstack.auth.dto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record ResendVerificationRequest(@NotBlank @Email @Size(max = 255) String email) { public ResendVerificationRequest { email = email == null ? null : email.trim(); } }
