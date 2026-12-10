package com.hexisnutrition.backend.googlecalendar;

import java.util.List;

/** Risultato di una lettura incrementale: gli eventi cambiati e il token per la lettura successiva. */
public record ModificheGoogle(List<EventoGoogle> eventi, String nextSyncToken) {
}
