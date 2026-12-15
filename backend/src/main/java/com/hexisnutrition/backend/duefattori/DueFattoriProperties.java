package com.hexisnutrition.backend.duefattori;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Blocco {@code app.due-fattori}: chiave AES (32 byte in Base64, env {@code DUE_FATTORI_KEY}) e interruttore
 * dell'obbligo (env {@code DUE_FATTORI_OBBLIGATORIO}).
 */
@ConfigurationProperties("app.due-fattori")
public record DueFattoriProperties(String chiave, boolean obbligatorio) {

    public boolean chiavePresente() {
        return chiave != null && !chiave.isBlank();
    }
}
