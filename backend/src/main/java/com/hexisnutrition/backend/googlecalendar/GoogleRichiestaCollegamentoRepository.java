package com.hexisnutrition.backend.googlecalendar;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.UUID;

public interface GoogleRichiestaCollegamentoRepository extends JpaRepository<GoogleRichiestaCollegamento, String> {

    void deleteByScadeIlBefore(Instant limite);

    void deleteByProfessionistaId(UUID professionistaId);
}
