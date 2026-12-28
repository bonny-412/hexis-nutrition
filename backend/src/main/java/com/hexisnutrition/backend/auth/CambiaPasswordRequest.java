package com.hexisnutrition.backend.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Cambio della password da sessione valida. La nuova password ha le stesse regole del reset; con il secondo fattore
 * attivo serve esattamente uno tra {@code codice} (TOTP) e {@code codiceRecupero}.
 */
public record CambiaPasswordRequest(@NotBlank @Size(max = 200) String passwordAttuale,
                                    @NotBlank @Size(min = 8, max = 72) String nuovaPassword,
                                    @Size(max = 100) String codice,
                                    @Size(max = 100) String codiceRecupero) {
}
