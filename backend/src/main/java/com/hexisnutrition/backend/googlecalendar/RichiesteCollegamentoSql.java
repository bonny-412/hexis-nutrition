package com.hexisnutrition.backend.googlecalendar;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Le due istruzioni atomiche sulle richieste di collegamento. Ognuna è una sola istruzione, fuori da ogni
 * transazione applicativa: due istruzioni concorrenti sulla stessa riga si serializzano sul lock di riga e la
 * seconda non trova più nulla.
 */
@Component
public class RichiesteCollegamentoSql {

    /** Ciò che resta di una richiesta consumata dalla conferma. */
    public record RichiestaConsumata(int versioneSessione, boolean oltreValidita, boolean oltreConferma,
                                     String codeVerifier, String codiceCifrato, String erroreGoogle) {
    }

    private final JdbcTemplate jdbc;

    public RichiesteCollegamentoSql(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Ritorno: una richiesta ritorna una volta sola. Restituisce il professionista se questo ritorno è quello che
     * l'ha registrata, vuoto se lo state non esiste o la richiesta era già ritornata. {@code ritornoHash} è l'hash del
     * segreto consegnato al solo browser che è tornato da Google.
     */
    public Optional<UUID> segnaRitornata(String state, String codiceCifrato, String errore, String ritornoHash) {
        return jdbc.query("""
                        UPDATE google_richieste_collegamento
                           SET ritornata_il = now(), codice_cifrato = ?, errore_google = ?, ritorno_hash = ?
                         WHERE state = ? AND ritornata_il IS NULL
                        RETURNING professionista_id""",
                (rs, i) -> rs.getObject(1, UUID.class), codiceCifrato, errore, ritornoHash, state).stream().findFirst();
    }

    /**
     * Conferma: la richiesta si consuma una volta sola, qualunque sia poi l'esito. I due termini si calcolano qui,
     * con l'orologio del database (lo stesso che scrive {@code creata_il} e {@code ritornata_il}).
     */
    public Optional<RichiestaConsumata> consuma(UUID professionistaId, String legameHash, String ritornoHash,
                                                int versioneSessione) {
        return jdbc.query("""
                        DELETE FROM google_richieste_collegamento
                         WHERE professionista_id = ? AND legame_hash = ? AND ritorno_hash = ?
                           AND versione_sessione = ? AND ritornata_il IS NOT NULL
                        RETURNING versione_sessione,
                                  (ritornata_il - creata_il) > interval '10 minutes' AS oltre_validita,
                                  (now() - ritornata_il) > interval '2 minutes' AS oltre_conferma,
                                  code_verifier, codice_cifrato, errore_google""",
                (rs, i) -> new RichiestaConsumata(rs.getInt("versione_sessione"),
                        rs.getBoolean("oltre_validita"), rs.getBoolean("oltre_conferma"),
                        rs.getString("code_verifier"), rs.getString("codice_cifrato"),
                        rs.getString("errore_google")),
                professionistaId, legameHash, ritornoHash, versioneSessione).stream().findFirst();
    }
}
