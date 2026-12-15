package com.hexisnutrition.backend.professionisti;

import com.hexisnutrition.backend.auth.StatoSessione;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ProfessionistaRepository extends JpaRepository<Professionista, UUID> {
    Optional<Professionista> findByEmail(String email);

    /** Versione di sessione e stato del secondo fattore in una sola lettura (filtro JWT, spec §11). */
    @Query("select new com.hexisnutrition.backend.auth.StatoSessione(p.versioneSessione, "
            + "case when p.totpSegretoCifrato is not null then true else false end) "
            + "from Professionista p where p.id = :id")
    Optional<StatoSessione> statoSessione(@Param("id") UUID id);

    /**
     * Blocca la riga in {@code FOR NO KEY UPDATE}: le verifiche si serializzano tra loro ma non confliggono con il
     * {@code FOR KEY SHARE} che le chiavi esterne (es. inserimento di una sfida) prendono sulla stessa riga:
     * con {@code FOR UPDATE} login e codice sullo stesso professionista andavano in deadlock.
     */
    @Query(value = "SELECT * FROM professionisti WHERE id = :id FOR NO KEY UPDATE", nativeQuery = true)
    Optional<Professionista> perVerifica(@Param("id") UUID id);

    /** Consumo condizionato di un passo TOTP (spec §6): 1 riga = passo speso ora, 0 = già usato o più vecchio. */
    @Modifying
    @Query("update Professionista p set p.ultimoPassoTotp = :passo "
            + "where p.id = :id and (p.ultimoPassoTotp is null or p.ultimoPassoTotp < :passo)")
    int consumaPassoTotp(@Param("id") UUID id, @Param("passo") long passo);

    /** Pulizia: i segreti in attivazione scaduti si cancellano (spec §6, scadenza di 10 minuti). */
    @Modifying
    @Query("update Professionista p set p.totpAttivazioneCifrato = null, p.totpAttivazioneScadeIl = null, "
            + "p.totpAttivazioneErrori = 0 where p.totpAttivazioneScadeIl < :ora")
    int cancellaAttivazioniScadute(@Param("ora") java.time.Instant ora);

    boolean existsByTotpSegretoCifratoIsNotNullOrTotpAttivazioneCifratoIsNotNull();
}
