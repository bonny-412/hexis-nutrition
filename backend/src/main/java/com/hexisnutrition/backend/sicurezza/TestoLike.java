package com.hexisnutrition.backend.sicurezza;

/**
 * Testo cercato dall'utente dentro un {@code LIKE}: {@code %} e {@code _} digitati vanno cercati alla lettera,
 * non come jolly (cercando "_" non deve uscire tutto). Il valore resta comunque un parametro, mai SQL.
 * Da usare sempre con {@code cb.like(espressione, pattern, TestoLike.ESCAPE)}.
 */
public final class TestoLike {

    public static final char ESCAPE = '\\';

    private TestoLike() {
    }

    /** Neutralizza i caratteri speciali del LIKE (e il carattere di escape stesso). */
    public static String letterale(String testo) {
        return testo.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
