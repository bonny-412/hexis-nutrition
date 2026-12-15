package com.hexisnutrition.backend.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Secondo passo del login: esattamente uno tra {@code codice} (TOTP) e {@code codiceRecupero}. */
public record AccessoCodiceRequest(@NotBlank @Size(max = 100) String sfida, @Size(max = 100) String codice,
                                   @Size(max = 100) String codiceRecupero,
                                   boolean ricordaDispositivo) {
}
