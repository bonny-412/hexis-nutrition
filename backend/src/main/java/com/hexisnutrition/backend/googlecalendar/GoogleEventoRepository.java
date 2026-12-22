package com.hexisnutrition.backend.googlecalendar;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoogleEventoRepository extends JpaRepository<GoogleEvento, UUID> {

    /**
     * Le righe da inviare a Google: da allineare, con il prossimo tentativo nullo o passato, di professionisti con
     * collegamento ATTIVO e senza una lettura dovuta. Prima le righe il cui appuntamento non esiste più (cancellazioni), poi per data crescente.
     */
    @Query("""
            SELECT e FROM GoogleEvento e
            JOIN GoogleCollegamento c ON c.professionistaId = e.professionistaId
            LEFT JOIN Appuntamento a ON a.id = e.appuntamentoId
            WHERE e.daAllineare = true
              AND (e.prossimoTentativo IS NULL OR e.prossimoTentativo <= :adesso)
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
              AND c.letturaDovuta = false
            ORDER BY CASE WHEN a.id IS NULL THEN 0 ELSE 1 END, a.data ASC
            """)
    List<GoogleEvento> daInviare(@Param("adesso") Instant adesso, Pageable lotto);

    Optional<GoogleEvento> findByProfessionistaIdAndEventoGoogleId(UUID professionistaId, String eventoGoogleId);

    List<GoogleEvento> findAllByProfessionistaIdAndEventoGoogleIdNotNull(UUID professionistaId);

    List<GoogleEvento> findAllByProfessionistaId(UUID professionistaId);

    void deleteByProfessionistaId(UUID professionistaId);

    long countByProfessionistaIdAndDaAllineareTrue(UUID professionistaId);

    /** Righe in errore definitivo o in attesa lunga (prossimo tentativo oltre la soglia): non si riproveranno a breve. */
    @Query("""
            SELECT COUNT(e) FROM GoogleEvento e
            WHERE e.professionistaId = :professionistaId AND e.daAllineare = true
              AND e.ultimoErrore IS NOT NULL AND e.prossimoTentativo > :soglia
            """)
    long contaConErrore(@Param("professionistaId") UUID professionistaId, @Param("soglia") Instant soglia);

    // --- Scritture mirate: ogni query tocca solo le proprie colonne, così nessuna sovrascrive una modifica concorrente.

    /** Segna la riga "da allineare" (la crea se manca) incrementando la versione, in un'unica istruzione atomica. */
    @Modifying
    @Query(value = """
            INSERT INTO google_eventi (appuntamento_id, professionista_id, da_allineare, da_allineare_dal, versione, tentativi)
            VALUES (:appuntamentoId, :professionistaId, true, :quando, 1, 0)
            ON CONFLICT (appuntamento_id) DO UPDATE SET
                da_allineare = true,
                da_allineare_dal = :quando,
                versione = google_eventi.versione + 1,
                tentativi = 0,
                prossimo_tentativo = NULL
            """, nativeQuery = true)
    void segna(@Param("appuntamentoId") UUID appuntamentoId, @Param("professionistaId") UUID professionistaId,
               @Param("quando") Instant quando);

    /**
     * Esito di un invio riuscito: id, etag, orari di Google, livello di dettaglio e formato inviati; azzera gli errori.
     * Non tocca "da allineare".
     */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e
            SET e.eventoGoogleId = :eventoGoogleId, e.etagInviato = :etag, e.aggiornatoGoogle = :aggiornato,
                e.orarioVisto = :orario, e.dettagliInviati = :dettagli, e.formatoInviato = :formato, e.tentativi = 0,
                e.prossimoTentativo = null, e.ultimoErrore = null
            WHERE e.appuntamentoId = :appuntamentoId
            """)
    int salvaEsito(@Param("appuntamentoId") UUID appuntamentoId, @Param("eventoGoogleId") String eventoGoogleId,
                   @Param("etag") String etag, @Param("aggiornato") Instant aggiornato, @Param("orario") String orario,
                   @Param("dettagli") DettagliGoogle dettagli, @Param("formato") short formato);

    /** Spegne "da allineare" solo se la versione non è cambiata durante l'invio. */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e SET e.daAllineare = false, e.daAllineareDal = null
            WHERE e.appuntamentoId = :appuntamentoId AND e.versione = :versione
            """)
    int spegniDaAllineare(@Param("appuntamentoId") UUID appuntamentoId, @Param("versione") long versione);

    /** Cancellazione riuscita: la riga si elimina solo se non è stata segnata di nuovo nel frattempo. */
    @Modifying
    @Query("DELETE FROM GoogleEvento e WHERE e.appuntamentoId = :appuntamentoId AND e.versione = :versione")
    int eliminaSeVersione(@Param("appuntamentoId") UUID appuntamentoId, @Param("versione") long versione);

    /** L'evento su Google non esiste più ma la riga è stata segnata di nuovo: la si riporta a "mai inviata". */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e
            SET e.eventoGoogleId = null, e.etagInviato = null, e.aggiornatoGoogle = null, e.orarioVisto = null,
                e.tentativi = 0, e.prossimoTentativo = null, e.ultimoErrore = null
            WHERE e.appuntamentoId = :appuntamentoId
            """)
    int dimenticaEvento(@Param("appuntamentoId") UUID appuntamentoId);

    /** Etag e orario di aggiornamento visti in lettura da Google. */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e SET e.etagInviato = :etag, e.aggiornatoGoogle = :aggiornato, e.orarioVisto = :orario
            WHERE e.appuntamentoId = :appuntamentoId
            """)
    int memorizza(@Param("appuntamentoId") UUID appuntamentoId, @Param("etag") String etag,
                  @Param("aggiornato") Instant aggiornato, @Param("orario") String orario);

    /** Errore temporaneo o definitivo: solo se la riga non è stata segnata di nuovo durante l'invio. */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e
            SET e.tentativi = e.tentativi + 1, e.prossimoTentativo = :prossimo, e.ultimoErrore = :errore
            WHERE e.appuntamentoId = :appuntamentoId AND e.versione = :versione
            """)
    int segnaErrore(@Param("appuntamentoId") UUID appuntamentoId, @Param("versione") long versione,
                    @Param("prossimo") Instant prossimo, @Param("errore") String errore);

    /** Nuovo collegamento: elimina le righe di appuntamenti che non esistono più. */
    @Modifying
    @Query("""
            DELETE FROM GoogleEvento e
            WHERE e.professionistaId = :professionistaId
              AND NOT EXISTS (SELECT 1 FROM Appuntamento a WHERE a.id = e.appuntamentoId)
            """)
    int eliminaOrfane(@Param("professionistaId") UUID professionistaId);

    /** Nuovo collegamento: tutte le righe tornano "mai inviate e non da allineare" (poi si segnano quelle da inviare). */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e
            SET e.eventoGoogleId = null, e.etagInviato = null, e.aggiornatoGoogle = null, e.orarioVisto = null,
                e.daAllineare = false, e.daAllineareDal = null, e.dettagliInviati = null, e.puliziaSaltataIl = null,
                e.tentativi = 0, e.prossimoTentativo = null, e.ultimoErrore = null
            WHERE e.professionistaId = :professionistaId
            """)
    int azzeraDelProfessionista(@Param("professionistaId") UUID professionistaId);

    /** Lotto di righe del professionista (anche mai inviate) per lo scollegamento. */
    List<GoogleEvento> findAllByProfessionistaId(UUID professionistaId, Pageable lotto);

    @Modifying
    @Query("DELETE FROM GoogleEvento e WHERE e.appuntamentoId = :appuntamentoId")
    int eliminaPerAppuntamento(@Param("appuntamentoId") UUID appuntamentoId);

    // --- Pulizia dei dettagli (§5.3) e del formato

    /**
     * Righe da ripulire: con evento su Google, non da allineare, non saltate, con il prossimo tentativo nullo o
     * scaduto, di professionisti con collegamento ATTIVO, e con dettagli inviati diversi da quelli impostati oppure
     * formato precedente a {@code formato}. Il formato si aggiorna solo per gli appuntamenti che finiscono da
     * {@code oggi} in avanti; i dettagli per tutti. Prima le righe con i dettagli da cambiare: un passaggio a ridotti
     * (privacy) non aspetta l'arretrato del formato.
     */
    @Query("""
            SELECT e.appuntamentoId FROM GoogleEvento e
            JOIN GoogleCollegamento c ON c.professionistaId = e.professionistaId
            LEFT JOIN Appuntamento a ON a.id = e.appuntamentoId
            WHERE e.eventoGoogleId IS NOT NULL
              AND (e.dettagliInviati IS NULL OR e.dettagliInviati <> c.dettagli
                   OR (e.formatoInviato < :formato AND COALESCE(a.dataFine, a.data) >= :oggi))
              AND e.daAllineare = false
              AND e.puliziaSaltataIl IS NULL
              AND (e.prossimoTentativo IS NULL OR e.prossimoTentativo <= :adesso)
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
              AND e.professionistaId NOT IN :esclusi
            ORDER BY CASE WHEN e.dettagliInviati IS NULL OR e.dettagliInviati <> c.dettagli THEN 0 ELSE 1 END,
                     e.appuntamentoId
            """)
    List<UUID> daPulire(@Param("adesso") Instant adesso, @Param("oggi") LocalDate oggi, @Param("formato") short formato,
                        @Param("esclusi") Collection<UUID> esclusi, Pageable lotto);

    /**
     * Dopo una pulizia riuscita l'etag si memorizza solo se l'orario su Google è quello già visto. Altrimenti l'evento
     * è stato spostato su Google e la lettura non l'ha ancora applicato: con l'etag nuovo lo scarterebbe come
     * "scritto da Hexis" e lo spostamento andrebbe perso.
     */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e SET e.etagInviato = :etag, e.aggiornatoGoogle = :aggiornato
            WHERE e.appuntamentoId = :appuntamentoId AND e.orarioVisto = :orario
            """)
    int memorizzaEtagSeStessoOrario(@Param("appuntamentoId") UUID appuntamentoId, @Param("orario") String orario,
                                    @Param("etag") String etag, @Param("aggiornato") Instant aggiornato);

    /**
     * Pulizia riuscita: solo se la riga ha ancora quell'evento, non è da allineare e la versione è quella da cui è
     * stato calcolato il contenuto (un invio normale completo nel frattempo l'avrebbe cambiata).
     */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e
            SET e.dettagliInviati = :dettagli, e.formatoInviato = :formato, e.tentativi = 0, e.prossimoTentativo = null
            WHERE e.appuntamentoId = :appuntamentoId AND e.eventoGoogleId = :eventoGoogleId AND e.daAllineare = false
              AND e.versione = :versione
            """)
    int salvaPulizia(@Param("appuntamentoId") UUID appuntamentoId, @Param("eventoGoogleId") String eventoGoogleId,
                     @Param("versione") long versione, @Param("dettagli") DettagliGoogle dettagli,
                     @Param("formato") short formato);

    /** Il livello di dettaglio presente su Google non è noto finché la patch non ha risposto. */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e SET e.dettagliInviati = null
            WHERE e.appuntamentoId = :appuntamentoId AND e.eventoGoogleId = :eventoGoogleId AND e.daAllineare = false
              AND e.versione = :versione
            """)
    int segnaDettagliIgnoti(@Param("appuntamentoId") UUID appuntamentoId,
                            @Param("eventoGoogleId") String eventoGoogleId, @Param("versione") long versione);

    /**
     * La patch è partita con un contenuto superato (l'appuntamento è cambiato e l'invio normale l'ha già riscritto
     * mentre si puliva): si rimette la riga da allineare, così l'invio normale riscrive l'evento con il contenuto
     * attuale. Solo se la riga ha ancora quell'evento e non è già da allineare (non si ricrea mai una riga).
     */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e
            SET e.daAllineare = true, e.daAllineareDal = :quando, e.versione = e.versione + 1,
                e.tentativi = 0, e.prossimoTentativo = null
            WHERE e.appuntamentoId = :appuntamentoId AND e.eventoGoogleId = :eventoGoogleId AND e.daAllineare = false
            """)
    int riallinea(@Param("appuntamentoId") UUID appuntamentoId, @Param("eventoGoogleId") String eventoGoogleId,
                  @Param("quando") Instant quando);

    /** Evento non raggiungibile su Google: la pulizia lo salta, senza toccare nient'altro. */
    @Modifying
    @Query("UPDATE GoogleEvento e SET e.puliziaSaltataIl = :quando WHERE e.appuntamentoId = :appuntamentoId")
    int segnaPuliziaSaltata(@Param("appuntamentoId") UUID appuntamentoId, @Param("quando") Instant quando);

    /** Errore temporaneo della pulizia: attesa crescente sulla riga (solo se non è da allineare). */
    @Modifying
    @Query("""
            UPDATE GoogleEvento e SET e.tentativi = e.tentativi + 1, e.prossimoTentativo = :prossimo
            WHERE e.appuntamentoId = :appuntamentoId AND e.daAllineare = false
            """)
    int segnaErrorePulizia(@Param("appuntamentoId") UUID appuntamentoId, @Param("prossimo") Instant prossimo);

    /** Nuovo cambio di impostazione o nuovo consenso: si riprovano anche gli eventi saltati. */
    @Modifying
    @Query("UPDATE GoogleEvento e SET e.puliziaSaltataIl = null WHERE e.professionistaId = :professionistaId")
    int azzeraPuliziaSaltata(@Param("professionistaId") UUID professionistaId);

    /** Passaggio a ridotti: invii e pulizie in attesa dopo un errore si riprovano subito. */
    @Modifying
    @Query("UPDATE GoogleEvento e SET e.prossimoTentativo = null WHERE e.professionistaId = :professionistaId")
    int azzeraAttese(@Param("professionistaId") UUID professionistaId);

    @Query("""
            SELECT COUNT(e) FROM GoogleEvento e
            JOIN GoogleCollegamento c ON c.professionistaId = e.professionistaId
            WHERE e.professionistaId = :professionistaId AND e.eventoGoogleId IS NOT NULL
              AND (e.dettagliInviati IS NULL OR e.dettagliInviati <> c.dettagli)
              AND e.puliziaSaltataIl IS NULL
            """)
    long contaDettagliDaAggiornare(@Param("professionistaId") UUID professionistaId);

    @Query("""
            SELECT COUNT(e) FROM GoogleEvento e
            JOIN GoogleCollegamento c ON c.professionistaId = e.professionistaId
            WHERE e.professionistaId = :professionistaId AND e.puliziaSaltataIl IS NOT NULL
              AND e.eventoGoogleId IS NOT NULL
              AND (e.dettagliInviati IS NULL OR e.dettagliInviati <> c.dettagli)
            """)
    long contaDettagliNonRaggiungibili(@Param("professionistaId") UUID professionistaId);
}
