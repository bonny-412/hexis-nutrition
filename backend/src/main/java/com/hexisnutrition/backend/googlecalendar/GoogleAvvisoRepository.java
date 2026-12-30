package com.hexisnutrition.backend.googlecalendar;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface GoogleAvvisoRepository extends JpaRepository<GoogleAvviso, UUID> {

    List<GoogleAvviso> findAllByProfessionistaIdAndLettoIlIsNullOrderByCreatoIlDesc(UUID professionistaId);

    /** Esiste già un avviso con questo testo per il professionista (letto o no). */
    boolean existsByProfessionistaIdAndTesto(UUID professionistaId, String testo);

    /** Segna come letti solo gli avvisi (ancora non letti) del professionista indicato. */
    @Modifying
    @Query("update GoogleAvviso a set a.lettoIl = :ora "
            + "where a.id in :ids and a.professionistaId = :professionistaId and a.lettoIl is null")
    int segnaLetti(@Param("professionistaId") UUID professionistaId,
                   @Param("ids") Collection<UUID> ids,
                   @Param("ora") Instant ora);

    @Modifying
    @Query("delete from GoogleAvviso a where a.lettoIl is not null and a.lettoIl < :limite")
    int eliminaLettiPrimaDi(@Param("limite") Instant limite);

    /** Il testo di un avviso contiene il nome del paziente: sparisce insieme agli appuntamenti a cui si riferisce. */
    @Modifying
    @Query("delete from GoogleAvviso a where a.professionistaId = :professionistaId and a.appuntamentoId in :ids")
    void eliminaDegliAppuntamenti(@Param("professionistaId") UUID professionistaId, @Param("ids") Collection<UUID> ids);
}
