package com.hexisnutrition.backend.auth;

import com.hexisnutrition.backend.duefattori.CodiciRecupero;
import com.hexisnutrition.backend.duefattori.DispositivoRicordatoRepository;
import com.hexisnutrition.backend.duefattori.SfidaAccessoRepository;
import com.hexisnutrition.backend.duefattori.TentativiAccesso;
import com.hexisnutrition.backend.duefattori.TentativiService;
import com.hexisnutrition.backend.duefattori.Totp;
import com.hexisnutrition.backend.duefattori.TroppiTentativiException;
import com.hexisnutrition.backend.duefattori.VerificaSecondoFattore;
import com.hexisnutrition.backend.inviti.TipoToken;
import com.hexisnutrition.backend.inviti.TokenAzioneRepository;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.sicurezza.ChiaveIllegibileException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Cambio della password di un professionista già autenticato. Come in {@code DueFattoriService}: una sola
 * transazione che blocca la riga del professionista e poi quella dei tentativi; un rifiuto che deve contare si
 * restituisce e si lancia dopo il commit. Password o codice sbagliati rispondono {@code 422}, non {@code 401}.
 */
@Service
public class CambiaPasswordService {

    private static final Logger log = LoggerFactory.getLogger(CambiaPasswordService.class);

    private sealed interface Esito {
    }

    private record Riuscito(String token) implements Esito {
    }

    private record Rifiuto(HttpStatus stato, String messaggio) implements Esito {
    }

    private record Bloccato(long minuti) implements Esito {
    }

    private final ProfessionistaRepository professionistaRepository;
    private final TokenAzioneRepository tokenAzioneRepository;
    private final DispositivoRicordatoRepository dispositivoRepository;
    private final SfidaAccessoRepository sfidaRepository;
    private final TentativiService tentativiService;
    private final VerificaSecondoFattore verificaSecondoFattore;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TransactionTemplate transazione;

    public CambiaPasswordService(ProfessionistaRepository professionistaRepository,
                                 TokenAzioneRepository tokenAzioneRepository,
                                 DispositivoRicordatoRepository dispositivoRepository,
                                 SfidaAccessoRepository sfidaRepository,
                                 TentativiService tentativiService,
                                 VerificaSecondoFattore verificaSecondoFattore,
                                 PasswordEncoder passwordEncoder,
                                 JwtService jwtService,
                                 PlatformTransactionManager transactionManager) {
        this.professionistaRepository = professionistaRepository;
        this.tokenAzioneRepository = tokenAzioneRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.sfidaRepository = sfidaRepository;
        this.tentativiService = tentativiService;
        this.verificaSecondoFattore = verificaSecondoFattore;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.transazione = new TransactionTemplate(transactionManager);
    }

    public CambiaPasswordResponse cambia(UUID id, CambiaPasswordRequest richiesta) {
        Esito esito;
        try {
            esito = transazione.execute(stato -> cambiaNellaTransazione(id, richiesta));
        } catch (ChiaveIllegibileException e) {
            // Transazione annullata: l'errore non conta sui contatori.
            log.error("Segreto del secondo fattore non decifrabile: la chiave non corrisponde a quella dei dati", e);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Non è possibile verificare il codice: contatta l'assistenza.");
        }
        if (esito instanceof Riuscito r) {
            return new CambiaPasswordResponse(r.token());
        }
        if (esito instanceof Bloccato b) {
            throw new TroppiTentativiException(b.minuti());
        }
        Rifiuto r = (Rifiuto) esito;
        throw new ResponseStatusException(r.stato(), r.messaggio());
    }

    private Esito cambiaNellaTransazione(UUID id, CambiaPasswordRequest richiesta) {
        Professionista p = professionistaRepository.perVerifica(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        TentativiAccesso riga = tentativiService.blocca(p.getEmail()); // 429 se bloccata

        // Formato del codice prima di tutto: un 400 non conta come tentativo.
        String codice = null;
        String recupero = null;
        if (p.isDueFattoriAttivo()) {
            boolean haCodice = richiesta.codice() != null && !richiesta.codice().isBlank();
            boolean haRecupero = richiesta.codiceRecupero() != null && !richiesta.codiceRecupero().isBlank();
            if (haCodice == haRecupero) {
                return new Rifiuto(HttpStatus.BAD_REQUEST,
                        "Indica il codice dell'app oppure un codice di recupero, non entrambi.");
            }
            if (haCodice) {
                codice = Totp.normalizzaCodice(richiesta.codice()).orElse(null);
                if (codice == null) {
                    return new Rifiuto(HttpStatus.BAD_REQUEST, "Il codice deve essere di 6 cifre.");
                }
            } else {
                recupero = CodiciRecupero.normalizza(richiesta.codiceRecupero());
                if (!CodiciRecupero.formatoValido(recupero)) {
                    return new Rifiuto(HttpStatus.BAD_REQUEST, "Il codice di recupero non è valido.");
                }
            }
        }

        if (!passwordEncoder.matches(richiesta.passwordAttuale(), p.getPasswordHash())) {
            tentativiService.erroreDiPassword(riga);
            return new Rifiuto(HttpStatus.UNPROCESSABLE_ENTITY, "La password attuale non è corretta.");
        }
        riga.setErroriPassword(0);

        if (p.isDueFattoriAttivo()) {
            if (!verificaSecondoFattore.verifica(p, riga, codice, recupero).riuscito()) {
                Instant ora = Instant.now();
                if (riga.getBloccatoFino() != null && riga.getBloccatoFino().isAfter(ora)) {
                    sfidaRepository.deleteByProfessionistaId(p.getId()); // il blocco chiude la sfida aperta
                    return new Bloccato(TentativiService.minutiRimasti(Duration.between(ora, riga.getBloccatoFino())));
                }
                return new Rifiuto(HttpStatus.UNPROCESSABLE_ENTITY, "Codice non valido.");
            }
            tentativiService.riuscito(riga);
        }

        p.cambiaPassword(passwordEncoder.encode(richiesta.nuovaPassword()));
        // Come nel reset: niente dispositivi ricordati, sfide aperte o link di reset che sopravvivano.
        dispositivoRepository.deleteByProfessionistaId(p.getId());
        sfidaRepository.deleteByProfessionistaId(p.getId());
        tokenAzioneRepository.deleteByTipoAndProfessionistaId(TipoToken.RESET_PASSWORD, p.getId());
        return new Riuscito(jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione()));
    }
}
