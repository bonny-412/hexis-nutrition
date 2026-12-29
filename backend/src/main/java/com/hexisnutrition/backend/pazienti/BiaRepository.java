package com.hexisnutrition.backend.pazienti;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BiaRepository extends JpaRepository<Bia, UUID> {
    Optional<Bia> findByVisitaId(UUID visitaId);

    List<Bia> findByVisitaIdIn(Collection<UUID> visitaIds);

    void deleteByVisitaId(UUID visitaId);
}
