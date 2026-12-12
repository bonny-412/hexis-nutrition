package com.hexisnutrition.backend.sicurezza;

/** Il valore cifrato non si decifra: dato corrotto, chiave cambiata o contesto (AAD) diverso. */
public class ChiaveIllegibileException extends RuntimeException {

    public ChiaveIllegibileException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
