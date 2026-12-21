package com.hexisnutrition.backend.googlecalendar;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoogleCollegamentoRepository extends JpaRepository<GoogleCollegamento, UUID> {

    List<GoogleCollegamento> findAllByStato(StatoCollegamento stato);

    /** Il collegamento di un account Google (l'indice unico garantisce al massimo uno). */
    Optional<GoogleCollegamento> findByGoogleSub(String googleSub);

    /** Esiste un collegamento con un token salvato e l'identità ancora da verificare (sub nullo). */
    boolean existsByGoogleSubIsNullAndRefreshTokenCifratoIsNotNull();

    /** Collegamenti con quella email e l'identità da verificare (sub nullo). */
    List<GoogleCollegamento> findAllByEmailGoogleIgnoreCaseAndGoogleSubIsNull(String emailGoogle);

    /** Un altro collegamento ha lo stesso {@code sub} (possibile solo con i duplicati preesistenti, §4.4). */
    boolean existsByGoogleSubAndProfessionistaIdNot(String googleSub, UUID professionistaId);

    /** Un altro collegamento ha la stessa email (senza badare alle maiuscole). */
    boolean existsByEmailGoogleIgnoreCaseAndProfessionistaIdNot(String emailGoogle, UUID professionistaId);

    /** Un altro collegamento ha la stessa email e l'identità ancora da verificare (sub nullo). */
    boolean existsByEmailGoogleIgnoreCaseAndGoogleSubIsNullAndProfessionistaIdNot(String emailGoogle,
                                                                                   UUID professionistaId);

    /** Collegamenti con un token salvato, negli stati indicati, e l'identità da verificare (sub nullo). */
    List<GoogleCollegamento> findAllByStatoInAndGoogleSubIsNullAndRefreshTokenCifratoIsNotNull(
            Collection<StatoCollegamento> stati);

    /** Salva il {@code sub} recuperato, ma solo se è ancora nullo (un consenso concorrente vince). */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c
            SET c.googleSub = :sub
            WHERE c.professionistaId = :professionistaId
              AND c.googleSub IS NULL
            """)
    int salvaSubSeNullo(@Param("professionistaId") UUID professionistaId, @Param("sub") String sub);

    /** Accesso revocato: solo un collegamento ATTIVO diventa DA_RIFARE (uno SCOLLEGANDO resta tale). */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c
            SET c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.DA_RIFARE,
                c.refreshTokenCifrato = null
            WHERE c.professionistaId = :professionistaId
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
            """)
    int segnaRevocato(@Param("professionistaId") UUID professionistaId);

    /** Sospensione: solo un collegamento ATTIVO diventa SOSPESO (DA_RIFARE e SCOLLEGANDO restano tali). */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c
            SET c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.SOSPESO,
                c.sospesoDal = :quando,
                c.motivoSospensione = :motivo
            WHERE c.professionistaId = :professionistaId
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
            """)
    int sospendi(@Param("professionistaId") UUID professionistaId, @Param("motivo") MotivoSospensione motivo,
                 @Param("quando") java.time.Instant quando);

    /** Riattivazione dopo il reset: solo SOSPESO con motivo RESET_PASSWORD torna ATTIVO. */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c
            SET c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO,
                c.sospesoDal = null,
                c.motivoSospensione = null,
                c.letturaDovuta = true
            WHERE c.professionistaId = :professionistaId
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.SOSPESO
              AND c.motivoSospensione = com.hexisnutrition.backend.googlecalendar.MotivoSospensione.RESET_PASSWORD
            """)
    int riattivaDopoReset(@Param("professionistaId") UUID professionistaId);

    /** Fine lettura con nuovo sync token: scritto solo se il collegamento e' ancora ATTIVO (un reset concorrente vince). */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c
            SET c.syncToken = :syncToken, c.ultimaLettura = :quando
            WHERE c.professionistaId = :professionistaId
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
            """)
    int salvaLetturaConToken(@Param("professionistaId") UUID professionistaId, @Param("syncToken") String syncToken,
                             @Param("quando") java.time.Instant quando);

    /** Come {@link #salvaLetturaConToken} ma lasciando il sync token com'e' (Google non ne ha restituito uno). */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c
            SET c.ultimaLettura = :quando
            WHERE c.professionistaId = :professionistaId
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
            """)
    int salvaLetturaSenzaToken(@Param("professionistaId") UUID professionistaId,
                               @Param("quando") java.time.Instant quando);

    /** Collegamenti riattivati che aspettano la prima lettura per riprendere a inviare. */
    @Query("""
            SELECT c.professionistaId FROM GoogleCollegamento c
            WHERE c.letturaDovuta = true
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
            """)
    List<UUID> conLetturaDovuta();

    @Modifying
    @Query("UPDATE GoogleCollegamento c SET c.letturaDovuta = false WHERE c.professionistaId = :professionistaId")
    int letturaFatta(@Param("professionistaId") UUID professionistaId);

    /** Cambia il livello di dettaglio solo di un collegamento ATTIVO. */
    @Modifying
    @Query("""
            UPDATE GoogleCollegamento c SET c.dettagli = :dettagli
            WHERE c.professionistaId = :professionistaId
              AND c.stato = com.hexisnutrition.backend.googlecalendar.StatoCollegamento.ATTIVO
            """)
    int impostaDettagli(@Param("professionistaId") UUID professionistaId, @Param("dettagli") DettagliGoogle dettagli);
}
