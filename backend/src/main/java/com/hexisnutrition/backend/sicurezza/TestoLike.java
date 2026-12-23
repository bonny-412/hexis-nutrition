package com.hexisnutrition.backend.sicurezza;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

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

    /**
     * Parole cercate, minuscole e già neutralizzate: ognuna va trovata per conto suo, in qualsiasi ordine
     * ("Anna Ferri", "pollo petto"). Spazi e virgole separano; se non c'è altro si cerca il testo com'è.
     */
    public static List<String> parole(String ricerca) {
        String minuscolo = ricerca.toLowerCase(Locale.ROOT);
        List<String> parole = Arrays.stream(minuscolo.split("[\\s,]+"))
                .filter(parola -> !parola.isEmpty())
                .distinct()
                .map(TestoLike::letterale)
                .toList();
        return parole.isEmpty() ? List.of(letterale(minuscolo)) : parole;
    }
}
