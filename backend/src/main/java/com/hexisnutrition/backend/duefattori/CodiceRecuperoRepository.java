package com.hexisnutrition.backend.duefattori;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface CodiceRecuperoRepository extends JpaRepository<CodiceRecupero, UUID> {
    List<CodiceRecupero> findByProfessionistaId(UUID professionistaId);

    long countByProfessionistaIdAndUsatoIlIsNull(UUID professionistaId);

    /** Consumo condizionato (spec §6): 1 riga = codice speso ora, 0 = inesistente o già usato. */
    @Modifying
    @Query("update CodiceRecupero c set c.usatoIl = :ora "
            + "where c.professionistaId = :id and c.impronta = :impronta and c.usatoIl is null")
    int consuma(@Param("id") UUID professionistaId, @Param("impronta") String impronta, @Param("ora") Instant ora);

    void deleteByProfessionistaId(UUID professionistaId);
}
