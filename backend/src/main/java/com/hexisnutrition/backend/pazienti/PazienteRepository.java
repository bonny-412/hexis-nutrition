package com.hexisnutrition.backend.pazienti;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PazienteRepository extends JpaRepository<Paziente, UUID>, JpaSpecificationExecutor<Paziente> {
    List<Paziente> findAllByProfessionistaId(UUID professionistaId);

    long countByProfessionistaIdAndArchiviato(UUID professionistaId, boolean archiviato);

    /** Archiviati, e non più tenuti con «Tieni», da prima di {@code soglia}: dal più vecchio. */
    @Query("""
            select p from Paziente p
            where p.professionistaId = :professionistaId and p.archiviato = true and p.archiviatoIl <= :soglia
              and (p.conservatoIl is null or p.conservatoIl <= :soglia)
            order by p.archiviatoIl, p.cognome, p.nome
            """)
    List<Paziente> archiviatiDaRivedere(@Param("professionistaId") UUID professionistaId, @Param("soglia") Instant soglia);

    Optional<Paziente> findByEmailAndStatoAccount(String email, StatoAccountPaziente statoAccount);

    @Query("select p.versioneSessione from Paziente p where p.id = :id")
    Optional<Integer> versioneSessione(@Param("id") UUID id);

    boolean existsByEmailAndStatoAccount(String email, StatoAccountPaziente statoAccount);

    /** Riga bloccata fino a fine transazione: visite e piani in salvataggio aspettano, poi falliscono senza orfani. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Paziente p where p.id = :id")
    Optional<Paziente> bloccaPerEliminare(@Param("id") UUID id);
}
