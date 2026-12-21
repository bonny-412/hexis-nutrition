package com.hexisnutrition.backend.auth;

import java.util.UUID;

/** Pubblicato nella transazione del reset della password di un professionista. */
public record PasswordReimpostata(UUID professionistaId) {
}
