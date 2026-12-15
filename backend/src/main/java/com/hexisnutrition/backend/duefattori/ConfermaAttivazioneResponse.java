package com.hexisnutrition.backend.duefattori;

import java.util.List;

/** Nuovo JWT (la versione di sessione è salita) e i codici di recupero, mostrati una volta sola. */
public record ConfermaAttivazioneResponse(String token, List<String> codiciRecupero) {
}
