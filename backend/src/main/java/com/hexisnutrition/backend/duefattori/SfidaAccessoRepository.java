package com.hexisnutrition.backend.duefattori;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SfidaAccessoRepository extends JpaRepository<SfidaAccesso, UUID> {
    /** Solo l'id del professionista: non porta l'entità nel contesto, così dopo i lock si rilegge la riga fresca. */
    @Query("select s.professionistaId from SfidaAccesso s where s.impronta = :impronta")
    Optional<UUID> professionistaDellaSfida(@Param("impronta") String impronta);

    Optional<SfidaAccesso> findByImpronta(String impronta);

    /** Consumo condizionato (spec §6): 1 riga = sfida chiusa ora, 0 = già usata, scaduta o con troppi errori. */
    @Modifying
    @Query("update SfidaAccesso s set s.usataIl = :ora where s.id = :id and s.usataIl is null "
            + "and s.scadeIl > :ora and s.errori < :maxErrori")
    int consuma(@Param("id") UUID id, @Param("ora") Instant ora, @Param("maxErrori") int maxErrori);

    @Modifying
    @Query("update SfidaAccesso s set s.errori = s.errori + 1 where s.id = :id")
    int contaErrore(@Param("id") UUID id);

    void deleteByProfessionistaId(UUID professionistaId);

    void deleteByScadeIlBefore(Instant istante);
}
