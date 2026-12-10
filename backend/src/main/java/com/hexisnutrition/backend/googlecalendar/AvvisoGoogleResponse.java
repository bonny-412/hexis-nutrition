package com.hexisnutrition.backend.googlecalendar;

import java.time.Instant;
import java.util.UUID;

public record AvvisoGoogleResponse(UUID id, UUID appuntamentoId, String testo, Instant creatoIl) {

    static AvvisoGoogleResponse da(GoogleAvviso avviso) {
        return new AvvisoGoogleResponse(avviso.getId(), avviso.getAppuntamentoId(), avviso.getTesto(), avviso.getCreatoIl());
    }
}
