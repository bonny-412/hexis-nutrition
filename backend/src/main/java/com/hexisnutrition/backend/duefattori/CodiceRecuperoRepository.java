package com.hexisnutrition.backend.duefattori;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CodiceRecuperoRepository extends JpaRepository<CodiceRecupero, UUID> {
    List<CodiceRecupero> findByProfessionistaId(UUID professionistaId);

    long countByProfessionistaIdAndUsatoIlIsNull(UUID professionistaId);

    void deleteByProfessionistaId(UUID professionistaId);
}
