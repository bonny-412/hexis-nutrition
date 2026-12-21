package com.hexisnutrition.backend.googlecalendar;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Recupero del {@code sub} dei collegamenti preesistenti (§4.3) e rilevamento dei duplicati (§4.4). Le chiamate a
 * Google avvengono fuori da ogni transazione; il salvataggio è un UPDATE condizionato a {@code google_sub} nullo.
 */
@Component
public class GoogleRecuperoSub {

    private static final Logger log = LoggerFactory.getLogger(GoogleRecuperoSub.class);

    static final String AVVISO_DUPLICATO =
            "Questo account Google è collegato anche a un altro profilo Hexis. Scollegalo da uno dei due.";

    /** Esito di un giro: sub salvati, collegamenti rimasti invariati per un errore, duplicati rilevati. */
    public record Riepilogo(int recuperati, int falliti, int duplicati) {
    }

    private record Candidato(UUID professionistaId, String tokenCifrato) {
    }

    private enum Esito { RECUPERATO, FALLITO, DUPLICATO }

    private final GoogleCalendarClient client;
    private final CifraturaToken cifratura;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final GoogleAvvisoRepository avvisoRepository;
    private final TransactionTemplate tx;

    public GoogleRecuperoSub(GoogleCalendarClient client, CifraturaToken cifratura,
                             GoogleCollegamentoRepository collegamentoRepository,
                             GoogleAvvisoRepository avvisoRepository,
                             PlatformTransactionManager transactionManager) {
        this.client = client;
        this.cifratura = cifratura;
        this.collegamentoRepository = collegamentoRepository;
        this.avvisoRepository = avvisoRepository;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** C'è almeno un collegamento con un token e l'identità ancora da verificare. */
    public boolean daFare() {
        return collegamentoRepository.existsByGoogleSubIsNullAndRefreshTokenCifratoIsNotNull();
    }

    /** Un giro su tutti i collegamenti ATTIVO/SOSPESO con token e {@code sub} nullo; il riepilogo va nel log. */
    public Riepilogo recuperaTutti() {
        List<Candidato> candidati = tx.execute(s -> collegamentoRepository
                .findAllByStatoInAndGoogleSubIsNullAndRefreshTokenCifratoIsNotNull(
                        List.of(StatoCollegamento.ATTIVO, StatoCollegamento.SOSPESO)).stream()
                .map(c -> new Candidato(c.getProfessionistaId(), c.getRefreshTokenCifrato()))
                .toList());
        int recuperati = 0;
        int falliti = 0;
        int duplicati = 0;
        for (Candidato candidato : candidati == null ? List.<Candidato>of() : candidati) {
            Esito esito;
            try {
                esito = recupera(candidato);
            } catch (RuntimeException e) {
                // Mai il messaggio dell'eccezione: potrebbe riportare dati della richiesta.
                log.warn("Recupero del sub Google non riuscito per il professionista {}: {}",
                        candidato.professionistaId(), e.getClass().getSimpleName());
                esito = Esito.FALLITO;
            }
            switch (esito) {
                case RECUPERATO -> recuperati++;
                case DUPLICATO -> duplicati++;
                default -> falliti++;
            }
        }
        Riepilogo riepilogo = new Riepilogo(recuperati, falliti, duplicati);
        log.info("Recupero dei sub Google: {} recuperati, {} falliti, {} duplicati", recuperati, falliti, duplicati);
        return riepilogo;
    }

    private Esito recupera(Candidato candidato) {
        UUID id = candidato.professionistaId();
        String token = cifratura.decifra(candidato.tokenCifrato());
        // Fuori da ogni transazione: chiama Google.
        Optional<String> sub = client.recuperaSub(token);
        if (sub.isEmpty() || sub.get().isBlank()) {
            log.info("Sub Google non ottenuto per il professionista {}: il collegamento resta com'è", id);
            return Esito.FALLITO;
        }
        String valore = sub.get();
        Optional<GoogleCollegamento> proprietario = tx.execute(s -> collegamentoRepository.findByGoogleSub(valore));
        if (proprietario.isPresent() && !proprietario.get().getProfessionistaId().equals(id)) {
            return duplicato(id, proprietario.get().getProfessionistaId());
        }
        Integer aggiornati;
        try {
            aggiornati = tx.execute(s -> collegamentoRepository.salvaSubSeNullo(id, valore));
        } catch (DataIntegrityViolationException e) {
            // L'indice unico: un altro professionista ha preso il sub dopo il controllo. La transazione è già
            // annullata, nessuna riga è rimasta a metà.
            Optional<GoogleCollegamento> altro = tx.execute(s -> collegamentoRepository.findByGoogleSub(valore));
            if (altro.isPresent() && !altro.get().getProfessionistaId().equals(id)) {
                return duplicato(id, altro.get().getProfessionistaId());
            }
            return Esito.FALLITO;
        }
        if (aggiornati == null || aggiornati == 0) {
            log.info("Il sub del professionista {} è già stato salvato da altri: niente da fare", id);
            return Esito.FALLITO;
        }
        return Esito.RECUPERATO;
    }

    private Esito duplicato(UUID id, UUID altroId) {
        log.error("Account Google collegato a due profili: professionista {} e professionista {}", id, altroId);
        tx.executeWithoutResult(s -> {
            for (UUID chi : List.of(id, altroId)) {
                // Un solo avviso per professionista, anche se il giro si ripete ogni ora.
                if (!avvisoRepository.existsByProfessionistaIdAndTesto(chi, AVVISO_DUPLICATO)) {
                    avvisoRepository.save(new GoogleAvviso(chi, null, AVVISO_DUPLICATO, Instant.now()));
                }
            }
        });
        return Esito.DUPLICATO;
    }
}
