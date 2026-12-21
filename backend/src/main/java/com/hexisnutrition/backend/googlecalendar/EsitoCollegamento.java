package com.hexisnutrition.backend.googlecalendar;

import com.fasterxml.jackson.annotation.JsonValue;

/** Esito della conferma di un collegamento a Google: il frontend mostra il messaggio corrispondente. */
public enum EsitoCollegamento {
    COLLEGATO("collegato"),
    SCADUTA("scaduta"),
    SESSIONE("sessione"),
    PERMESSI("permessi"),
    ACCOUNT("account"),
    ACCOUNT_IN_USO("account-in-uso"),
    ERRORE("errore");

    private final String codice;

    EsitoCollegamento(String codice) {
        this.codice = codice;
    }

    @JsonValue
    public String codice() {
        return codice;
    }
}
