package com.hexisnutrition.backend.duefattori;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * Contatori dei tentativi per email normalizzata (spec §6). Va chiamato <b>dentro</b> una transazione già aperta
 * (MANDATORY): la riga resta bloccata con {@code SELECT … FOR UPDATE} fino al commit, così due tentativi sulla stessa
 * email non si sovrappongono e il limite è esatto anche con richieste parallele. {@code RigaTentativi} della spec
 * è l'entità {@link TentativiAccesso}, gestita dal contesto di persistenza: le modifiche si salvano al commit.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class TentativiService {

    static final int MAX_ERRORI_PASSWORD = 10;
    static final int MAX_ERRORI_CODICE = 5;
    private static final Duration BLOCCO_PASSWORD = Duration.ofMinutes(15);

    private final TentativiAccessoRepository repository;
    private final EntityManager entityManager;

    public TentativiService(TentativiAccessoRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    /** Crea la riga se manca, la blocca per aggiornamento e rifiuta con 429 se l'email è bloccata. */
    public TentativiAccesso blocca(String email) {
        String normalizzata = email.trim().toLowerCase(Locale.ROOT);
        entityManager.createNativeQuery("INSERT INTO tentativi_accesso (email) VALUES (:email) ON CONFLICT DO NOTHING")
                .setParameter("email", normalizzata)
                .executeUpdate();
        TentativiAccesso riga = repository.perAggiornamento(normalizzata).orElseThrow();
        Instant ora = Instant.now();
        if (riga.getBloccatoFino() != null && riga.getBloccatoFino().isAfter(ora)) {
            throw new TroppiTentativiException(minutiRimasti(Duration.between(ora, riga.getBloccatoFino())));
        }
        return riga;
    }

    /** Minuti rimasti arrotondati per eccesso (840,5 s -> 15), mai meno di 1. */
    public static long minutiRimasti(Duration rimasto) {
        return Math.max(1, (rimasto.toMillis() + 59_999) / 60_000);
    }

    public void erroreDiPassword(TentativiAccesso riga) {
        riga.setErroriPassword(riga.getErroriPassword() + 1);
        if (riga.getErroriPassword() >= MAX_ERRORI_PASSWORD) {
            riga.setBloccatoFino(Instant.now().plus(BLOCCO_PASSWORD));
            riga.setErroriPassword(0);
        }
    }

    public void erroreDiCodice(TentativiAccesso riga) {
        riga.setErroriCodice(riga.getErroriCodice() + 1);
        if (riga.getErroriCodice() >= MAX_ERRORI_CODICE) {
            int consecutivi = riga.getBlocchiCodiceConsecutivi();
            Duration durata = consecutivi == 0 ? Duration.ofMinutes(15)
                    : consecutivi == 1 ? Duration.ofMinutes(60) : Duration.ofHours(24);
            riga.setBloccatoFino(Instant.now().plus(durata));
            riga.setBlocchiCodiceConsecutivi(consecutivi + 1);
            riga.setErroriCodice(0);
        }
    }

    public void riuscito(TentativiAccesso riga) {
        riga.setErroriPassword(0);
        riga.setErroriCodice(0);
        riga.setBlocchiCodiceConsecutivi(0);
        riga.setBloccatoFino(null);
    }
}
