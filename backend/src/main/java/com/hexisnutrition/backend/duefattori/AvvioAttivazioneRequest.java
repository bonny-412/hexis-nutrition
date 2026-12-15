package com.hexisnutrition.backend.duefattori;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AvvioAttivazioneRequest(@NotBlank @Size(max = 200) String password) {
}
