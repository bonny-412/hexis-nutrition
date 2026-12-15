package com.hexisnutrition.backend.duefattori;

import jakarta.validation.constraints.Size;

/** Serve il codice dell'app. {@code codiceRecupero} esiste solo per rifiutarlo con un messaggio chiaro (400). */
public record RigeneraCodiciRequest(@Size(max = 100) String codice, @Size(max = 100) String codiceRecupero) {
}
