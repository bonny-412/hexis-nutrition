package com.hexisnutrition.backend.duefattori;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Password più esattamente uno tra {@code codice} (TOTP) e {@code codiceRecupero}. */
public record DisattivazioneRequest(@NotBlank @Size(max = 200) String password, @Size(max = 100) String codice,
                                    @Size(max = 100) String codiceRecupero) {
}
