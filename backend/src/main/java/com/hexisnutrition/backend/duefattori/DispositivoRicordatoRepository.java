package com.hexisnutrition.backend.duefattori;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface DispositivoRicordatoRepository extends JpaRepository<DispositivoRicordato, UUID> {
    Optional<DispositivoRicordato> findByImpronta(String impronta);

    void deleteByProfessionistaId(UUID professionistaId);

    void deleteByScadeIlBefore(Instant istante);
}
