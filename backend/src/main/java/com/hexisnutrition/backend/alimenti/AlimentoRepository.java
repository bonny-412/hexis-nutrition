package com.hexisnutrition.backend.alimenti;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AlimentoRepository extends JpaRepository<Alimento, UUID>, JpaSpecificationExecutor<Alimento> {

    /**
     * Alimenti che il professionista ha messo nei suoi piani, dal più recente. Le righe si riscrivono a ogni
     * salvataggio, quindi il momento è quello dell'ultima modifica del piano; a parità, prima i più ripetuti.
     */
    @Query(value = """
            select u.alimento_id
            from (
                select r.alimento_id, pa.aggiornato_il
                from piani_alimentari pa
                join pasti p on p.piano_id = pa.id
                join piano_alimento_righe r on r.pasto_id = p.id
                where pa.professionista_id = :professionistaId
                union all
                select r.alimento_id, pa.aggiornato_il
                from piani_alimentari pa
                join piano_esempi e on e.piano_id = pa.id
                join piano_alimento_righe r on r.esempio_id = e.id
                where pa.professionista_id = :professionistaId
            ) u
            join alimenti a on a.id = u.alimento_id
            where a.professionista_id is null or a.professionista_id = :professionistaId
            group by u.alimento_id
            order by max(u.aggiornato_il) desc, count(*) desc, u.alimento_id
            limit :massimo
            """, nativeQuery = true)
    List<UUID> usatiDiRecente(@Param("professionistaId") UUID professionistaId, @Param("massimo") int massimo);
}
