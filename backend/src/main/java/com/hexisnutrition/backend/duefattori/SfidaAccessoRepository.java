package com.hexisnutrition.backend.duefattori;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SfidaAccessoRepository extends JpaRepository<SfidaAccesso, UUID> {
    Optional<SfidaAccesso> findByImpronta(String impronta);

    void deleteByProfessionistaId(UUID professionistaId);

    void deleteByScadeIlBefore(Instant istante);
}
