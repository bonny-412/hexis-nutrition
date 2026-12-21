package com.hexisnutrition.backend.googlecalendar;

/** La lettura trova il collegamento non più attivo (sospeso o scollegato): si interrompe senza applicare altro. */
class CollegamentoNonAttivoException extends RuntimeException {
    CollegamentoNonAttivoException() {
        super("Collegamento Google non più attivo", null, false, false);
    }
}
