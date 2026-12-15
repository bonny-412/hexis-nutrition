package com.hexisnutrition.backend.duefattori;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfermaAttivazioneRequest(@NotBlank @Size(max = 100) String codice) {
}
