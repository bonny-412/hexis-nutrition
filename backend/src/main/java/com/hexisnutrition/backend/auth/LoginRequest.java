package com.hexisnutrition.backend.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code dispositivo}: token del dispositivo ricordato per quell'email, se il browser ce l'ha. */
public record LoginRequest(@NotBlank @Email String email, @NotBlank String password,
                           @Size(max = 100) String dispositivo) {
}
