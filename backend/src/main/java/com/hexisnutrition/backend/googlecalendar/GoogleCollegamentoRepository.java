package com.hexisnutrition.backend.googlecalendar;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface GoogleCollegamentoRepository extends JpaRepository<GoogleCollegamento, UUID> {

    List<GoogleCollegamento> findAllByStato(StatoCollegamento stato);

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
}
