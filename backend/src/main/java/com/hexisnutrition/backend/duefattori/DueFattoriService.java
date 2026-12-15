package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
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
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Attivazione e gestione del secondo fattore (spec §6, §7, §8, §14). Ogni operazione è una sola transazione che
 * blocca la riga del professionista ({@code perVerifica}) e, se usa password o codici, quella dei tentativi della
 * sua email. I contatori sono modifiche all'entità salvate al commit: un rifiuto che deve contare si restituisce
 * come risultato e si lancia <b>dopo</b> il commit (stesso schema di {@code AuthService.login}).
 * <p>
 * Password o codice sbagliati rispondono {@code 422}, non {@code 401}: qui l'utente è già autenticato e il client
 * legge ogni {@code 401} come "sessione scaduta".
 */
@Service
public class DueFattoriService {

    private static final Logger log = LoggerFactory.getLogger(DueFattoriService.class);

    private static final Duration DURATA_ATTIVAZIONE = Duration.ofMinutes(10);
    private static final int MAX_ERRORI_ATTIVAZIONE = 5;
    private static final String MESSAGGIO_CHIAVE_ILLEGIBILE =
            "Non è possibile verificare il codice: contatta l'assistenza.";

    private sealed interface Risultato<T> {
    }

    private record Ok<T>(T valore) implements Risultato<T> {
    }

    private record Rifiuto<T>(HttpStatus stato, String messaggio) implements Risultato<T> {
    }

    /** Il codice sbagliato che ha fatto scattare il blocco: 429 subito, dopo il commit. */
    private record Bloccato<T>(long minuti) implements Risultato<T> {
    }

    private final ProfessionistaRepository professionistaRepository;
    private final CodiceRecuperoRepository codiceRecuperoRepository;
    private final DispositivoRicordatoRepository dispositivoRepository;
    private final SfidaAccessoRepository sfidaRepository;
    private final TentativiService tentativiService;
    private final VerificaSecondoFattore verificaSecondoFattore;
    private final CifraturaDueFattori cifratura;
    private final DueFattoriProperties proprieta;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TransactionTemplate transazione;

    public DueFattoriService(ProfessionistaRepository professionistaRepository,
                             CodiceRecuperoRepository codiceRecuperoRepository,
                             DispositivoRicordatoRepository dispositivoRepository,
                             SfidaAccessoRepository sfidaRepository,
                             TentativiService tentativiService,
                             VerificaSecondoFattore verificaSecondoFattore,
                             CifraturaDueFattori cifratura,
                             DueFattoriProperties proprieta,
                             PasswordEncoder passwordEncoder,
                             JwtService jwtService,
                             PlatformTransactionManager transactionManager) {
        this.professionistaRepository = professionistaRepository;
        this.codiceRecuperoRepository = codiceRecuperoRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.sfidaRepository = sfidaRepository;
        this.tentativiService = tentativiService;
        this.verificaSecondoFattore = verificaSecondoFattore;
        this.cifratura = cifratura;
        this.proprieta = proprieta;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.transazione = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- avvio

    public AttivazioneResponse avviaAttivazione(UUID id, String password) {
        richiediFunzioneAttiva();
        return esegui(() -> {
            Professionista p = bloccaProfessionista(id);
            TentativiAccesso riga = tentativiService.blocca(p.getEmail());
            if (p.isDueFattoriAttivo()) {
                return new Rifiuto<>(HttpStatus.CONFLICT, "Il secondo fattore è già attivo.");
            }
            if (!passwordEncoder.matches(password, p.getPasswordHash())) {
                tentativiService.erroreDiPassword(riga);
                return new Rifiuto<>(HttpStatus.UNPROCESSABLE_ENTITY, "Password non corretta.");
            }
            riga.setErroriPassword(0); // password giusta: azzera solo i suoi errori, come nel login
            byte[] segreto = Totp.nuovoSegreto();
            p.iniziaAttivazione(cifratura.cifraAttivazione(p.getId(), segreto), Instant.now().plus(DURATA_ATTIVAZIONE));
            String base32 = Base32.encode(segreto);
            return new Ok<>(new AttivazioneResponse(inGruppi(base32), Totp.uri(p.getEmail(), base32)));
        });
    }

    // -------------------------------------------------------------- conferma

    public ConfermaAttivazioneResponse confermaAttivazione(UUID id, String codiceGrezzo) {
        richiediFunzioneAttiva();
        String codice = Totp.normalizzaCodice(codiceGrezzo).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il codice deve essere di 6 cifre."));
        return esegui(() -> {
            Professionista p = bloccaProfessionista(id);
            // Già attivo (es. la conferma di un'altra scheda): l'attivazione è chiusa, nulla da confermare → 410.
            Instant ora = Instant.now();
            if (p.getTotpAttivazioneCifrato() == null || !p.getTotpAttivazioneScadeIl().isAfter(ora)) {
                p.annullaAttivazione();
                return new Rifiuto<>(HttpStatus.GONE, "Attivazione scaduta: ricomincia.");
            }
            byte[] segreto = cifratura.decifraAttivazione(p.getId(), p.getTotpAttivazioneCifrato());
            OptionalLong passo = Totp.verifica(segreto, codice, ora);
            if (passo.isEmpty()) {
                // Errori di battitura: contano sul segreto in attivazione, non sul contatore del login.
                if (p.erroreAttivazione() >= MAX_ERRORI_ATTIVAZIONE) {
                    p.annullaAttivazione();
                    return new Rifiuto<>(HttpStatus.GONE, "Troppi codici errati: l'attivazione è annullata, ricomincia.");
                }
                return new Rifiuto<>(HttpStatus.UNPROCESSABLE_ENTITY, "Codice non valido.");
            }
            p.attivaDueFattori(cifratura.cifraSegreto(p.getId(), segreto), passo.getAsLong(), ora);
            cancellaMaterialeDiAccesso(p.getId());
            List<String> codici = salvaNuoviCodici(p.getId());
            String token = jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione());
            return new Ok<>(new ConfermaAttivazioneResponse(token, codici));
        });
    }

    // ---------------------------------------------------------- disattivazione

    /**
     * Disattiva il secondo fattore (password + codice dell'app o di recupero). Vale anche con l'obbligo acceso:
     * serve a riconfigurare l'app dopo aver perso il telefono. L'obbligo resta, perché il filtro JWT risponde
     * 403 DUE_FATTORI_DA_CONFIGURARE su ogni rotta non esente finché il secondo fattore è spento. In quel caso
     * le altre sessioni vengono chiuse (versione di sessione + 1) e si restituisce un nuovo JWT per quella
     * corrente; senza obbligo non c'è corpo (null).
     */
    public DisattivazioneResponse disattiva(UUID id, DisattivazioneRequest richiesta) {
        richiediFunzioneAttiva();
        boolean haCodice = richiesta.codice() != null && !richiesta.codice().isBlank();
        boolean haRecupero = richiesta.codiceRecupero() != null && !richiesta.codiceRecupero().isBlank();
        if (haCodice == haRecupero) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Indica il codice dell'app oppure un codice di recupero, non entrambi.");
        }
        String codice = null;
        String recupero = null;
        if (haCodice) {
            codice = codiceTotp(richiesta.codice());
        } else {
            recupero = CodiciRecupero.normalizza(richiesta.codiceRecupero());
            if (!CodiciRecupero.formatoValido(recupero)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il codice di recupero non è valido.");
            }
        }
        String codiceFinale = codice;
        String recuperoFinale = recupero;
        return esegui(() -> {
            Professionista p = bloccaProfessionista(id);
            TentativiAccesso riga = tentativiService.blocca(p.getEmail());
            if (!p.isDueFattoriAttivo()) {
                return new Rifiuto<DisattivazioneResponse>(HttpStatus.CONFLICT, "Il secondo fattore non è attivo.");
            }
            if (!passwordEncoder.matches(richiesta.password(), p.getPasswordHash())) {
                tentativiService.erroreDiPassword(riga);
                return new Rifiuto<DisattivazioneResponse>(HttpStatus.UNPROCESSABLE_ENTITY, "Password non corretta.");
            }
            riga.setErroriPassword(0);
            var esito = verificaSecondoFattore.verifica(p, riga, codiceFinale, recuperoFinale);
            if (!esito.riuscito()) {
                return rifiutoPerCodice(p, riga);
            }
            tentativiService.riuscito(riga);
            p.disattivaDueFattori();
            cancellaMaterialeDiAccesso(p.getId());
            if (!proprieta.obbligatorio()) {
                return new Ok<DisattivazioneResponse>(null);
            }
            p.invalidaSessioni();
            return new Ok<>(new DisattivazioneResponse(
                    jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione())));
        });
    }

    // ------------------------------------------------------------ rigenerazione

    public CodiciRecuperoResponse rigeneraCodici(UUID id, RigeneraCodiciRequest richiesta) {
        richiediFunzioneAttiva();
        if (richiesta.codiceRecupero() != null && !richiesta.codiceRecupero().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Per rigenerare i codici serve il codice dell'app, non un codice di recupero.");
        }
        if (richiesta.codice() == null || richiesta.codice().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inserisci il codice dell'app.");
        }
        String codice = codiceTotp(richiesta.codice());
        return esegui(() -> {
            Professionista p = bloccaProfessionista(id);
            TentativiAccesso riga = tentativiService.blocca(p.getEmail());
            if (!p.isDueFattoriAttivo()) {
                return new Rifiuto<CodiciRecuperoResponse>(HttpStatus.CONFLICT, "Il secondo fattore non è attivo.");
            }
            var esito = verificaSecondoFattore.verifica(p, riga, codice, null);
            if (!esito.riuscito()) {
                return rifiutoPerCodice(p, riga);
            }
            tentativiService.riuscito(riga);
            codiceRecuperoRepository.deleteByProfessionistaId(p.getId());
            codiceRecuperoRepository.flush();
            return new Ok<>(new CodiciRecuperoResponse(salvaNuoviCodici(p.getId())));
        });
    }

    // ------------------------------------------------------------- dispositivi

    public void dimenticaDispositivi(UUID id) {
        richiediFunzioneAttiva();
        esegui(() -> {
            Professionista p = bloccaProfessionista(id);
            dispositivoRepository.deleteByProfessionistaId(p.getId());
            return new Ok<Void>(null);
        });
    }

    // ----------------------------------------------------------------- comuni

    private void richiediFunzioneAttiva() {
        if (!cifratura.disponibile()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static String codiceTotp(String grezzo) {
        return Totp.normalizzaCodice(grezzo).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il codice deve essere di 6 cifre."));
    }

    private Professionista bloccaProfessionista(UUID id) {
        return professionistaRepository.perVerifica(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    /** Codice sbagliato già contato sulla riga: se ha fatto scattare il blocco, 429 subito e la sfida aperta si chiude. */
    private <T> Risultato<T> rifiutoPerCodice(Professionista p, TentativiAccesso riga) {
        Instant ora = Instant.now();
        if (riga.getBloccatoFino() != null && riga.getBloccatoFino().isAfter(ora)) {
            sfidaRepository.deleteByProfessionistaId(p.getId());
            return new Bloccato<>(TentativiService.minutiRimasti(Duration.between(ora, riga.getBloccatoFino())));
        }
        return new Rifiuto<>(HttpStatus.UNPROCESSABLE_ENTITY, "Codice non valido.");
    }

    /** Dispositivi ricordati e sfide aperte non devono sopravvivere a un cambio di secondo fattore. */
    private void cancellaMaterialeDiAccesso(UUID professionistaId) {
        dispositivoRepository.deleteByProfessionistaId(professionistaId);
        sfidaRepository.deleteByProfessionistaId(professionistaId);
        codiceRecuperoRepository.deleteByProfessionistaId(professionistaId);
        codiceRecuperoRepository.flush();
    }

    private List<String> salvaNuoviCodici(UUID professionistaId) {
        List<String> codici = CodiciRecupero.genera();
        for (String c : codici) {
            codiceRecuperoRepository.save(new CodiceRecupero(professionistaId,
                    CodiciRecupero.impronta(CodiciRecupero.normalizza(c))));
        }
        return codici;
    }

    private static String inGruppi(String base32) {
        return String.join(" ", base32.split("(?<=\\G.{4})"));
    }

    private <T> T esegui(Supplier<Risultato<T>> operazione) {
        Risultato<T> risultato;
        try {
            risultato = transazione.execute(stato -> operazione.get());
        } catch (ChiaveIllegibileException e) {
            // Transazione annullata: l'errore non conta sui contatori (spec §9, chiave sbagliata a runtime).
            log.error("Segreto del secondo fattore non decifrabile: la chiave non corrisponde a quella dei dati", e);
            throw new ResponseStatusException(HttpStatus.CONFLICT, MESSAGGIO_CHIAVE_ILLEGIBILE);
        }
        if (risultato instanceof Rifiuto<T> r) {
            throw new ResponseStatusException(r.stato(), r.messaggio());
        }
        if (risultato instanceof Bloccato<T> b) {
            throw new TroppiTentativiException(b.minuti());
        }
        return ((Ok<T>) risultato).valore();
    }
}
