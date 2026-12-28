package com.hexisnutrition.backend.auth;

/** JWT nuovo per la sessione in uso: quelli emessi prima del cambio non valgono più. */
public record CambiaPasswordResponse(String token) {
}
