package com.hexisnutrition.backend.agenda;

/** Esito dell'applicazione in agenda di una modifica fatta su Google. */
public sealed interface EsitoModificaDaGoogle {

    /** Modifica salvata; {@code sovrapposta} se l'appuntamento ora si sovrappone ad altri impegni. */
    record Applicata(boolean sovrapposta) implements EsitoModificaDaGoogle {
    }

    /** Modifica non valida, non applicata; {@code avvisa} dice se mostrare un avviso al professionista. */
    record Rifiutata(String motivo, boolean avvisa) implements EsitoModificaDaGoogle {
    }

    /** Nessun effetto in Hexis (es. visita annullata). */
    record Ignorata() implements EsitoModificaDaGoogle {
    }
}
