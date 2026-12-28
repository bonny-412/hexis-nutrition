package com.hexisnutrition.backend.auth;

import com.hexisnutrition.backend.email.EmailSender;
import com.hexisnutrition.backend.inviti.TipoToken;
import com.hexisnutrition.backend.inviti.TokenAzione;
import com.hexisnutrition.backend.inviti.TokenAzioneRepository;
import com.hexisnutrition.backend.inviti.TokenNonValidoException;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.pazienti.StatoAccountPaziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.duefattori.CifraturaDueFattori;
import com.hexisnutrition.backend.duefattori.CodiceRecuperoRepository;
import com.hexisnutrition.backend.duefattori.CodiciRecupero;
import com.hexisnutrition.backend.duefattori.DispositivoRicordato;
import com.hexisnutrition.backend.duefattori.DispositivoRicordatoRepository;
import com.hexisnutrition.backend.duefattori.DueFattoriProperties;
import com.hexisnutrition.backend.duefattori.SfidaAccesso;
import com.hexisnutrition.backend.duefattori.SfidaAccessoRepository;
import com.hexisnutrition.backend.duefattori.TentativiAccesso;
import com.hexisnutrition.backend.duefattori.TentativiService;
import com.hexisnutrition.backend.duefattori.Totp;
import com.hexisnutrition.backend.duefattori.TroppiTentativiException;
import com.hexisnutrition.backend.duefattori.VerificaSecondoFattore;
import com.hexisnutrition.backend.sicurezza.ChiaveIllegibileException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final ProfessionistaRepository professionistaRepository;
    private final PazienteRepository pazienteRepository;
    private final TokenAzioneRepository tokenAzioneRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EmailSender emailSender;
    private final ApplicationEventPublisher eventi;
    private final String frontendUrl;
    /** Hash fisso: per un'email inesistente si fa comunque un confronto BCrypt, così i tempi non la tradiscono. */
    private final String hashFinto;
    private final TransactionTemplate transazione;
    private final TentativiService tentativiService;
    private final CifraturaDueFattori cifraturaDueFattori;
    private final SfidaAccessoRepository sfidaRepository;
    private final DispositivoRicordatoRepository dispositivoRepository;
    private final CodiceRecuperoRepository codiceRecuperoRepository;
    private final VerificaSecondoFattore verificaSecondoFattore;
    private final DueFattoriProperties dueFattoriProprieta;

    public AuthService(ProfessionistaRepository professionistaRepository,
                        PazienteRepository pazienteRepository,
                        TokenAzioneRepository tokenAzioneRepository,
                        PasswordEncoder passwordEncoder,
                        JwtService jwtService,
                        EmailSender emailSender,
                        ApplicationEventPublisher eventi,
                        @Value("${app.frontend-professionisti.url}") String frontendUrl,
                        PlatformTransactionManager transactionManager,
                        TentativiService tentativiService,
                        CifraturaDueFattori cifraturaDueFattori,
                        SfidaAccessoRepository sfidaRepository,
                        DispositivoRicordatoRepository dispositivoRepository,
                        CodiceRecuperoRepository codiceRecuperoRepository,
                        VerificaSecondoFattore verificaSecondoFattore,
                        DueFattoriProperties dueFattoriProprieta) {
        this.professionistaRepository = professionistaRepository;
        this.pazienteRepository = pazienteRepository;
        this.tokenAzioneRepository = tokenAzioneRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.emailSender = emailSender;
        this.eventi = eventi;
        this.frontendUrl = frontendUrl;
        this.hashFinto = passwordEncoder.encode("password-finta-per-i-tempi");
        this.transazione = new TransactionTemplate(transactionManager);
        this.tentativiService = tentativiService;
        this.cifraturaDueFattori = cifraturaDueFattori;
        this.sfidaRepository = sfidaRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.codiceRecuperoRepository = codiceRecuperoRepository;
        this.verificaSecondoFattore = verificaSecondoFattore;
        this.dueFattoriProprieta = dueFattoriProprieta;
    }

    private static final Duration DURATA_SFIDA = Duration.ofMinutes(5);
    private static final Duration DURATA_DISPOSITIVO = Duration.ofDays(30);
    private static final int MAX_ERRORI_SFIDA = 5;
    private static final String MESSAGGIO_SFIDA_SCADUTA = "Codice scaduto, inserisci di nuovo la password.";
    private static final String MESSAGGIO_CHIAVE_ILLEGIBILE =
            "Non è possibile verificare il codice: contatta l'assistenza.";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Risultato di una transazione di accesso: l'eccezione 401 si lancia dopo il commit, così i contatori restano. */
    private sealed interface EsitoTransazione {
    }

    private record Risposta(LoginResponse risposta) implements EsitoTransazione {
    }

    /** Il codice sbagliato che ha fatto scattare il blocco: 429 subito, dopo il commit. */
    private record Bloccato(long minuti) implements EsitoTransazione {
    }

    private enum Rifiuto implements EsitoTransazione {
        ERRORE_PASSWORD, ERRORE_CODICE, SFIDA_NON_VALIDA
    }

    public LoginResponse login(String email, String password, String dispositivo) {
        // Sempre con i contatori (spec §2), anche a funzione spenta: senza chiave il controllo all'avvio garantisce
        // che nessun professionista ha il secondo fattore, quindi la sfida non scatta mai.
        EsitoTransazione esito = transazione.execute(stato -> loginConContatori(email, password, dispositivo));
        if (esito instanceof Risposta r) {
            return r.risposta();
        }
        throw new CredenzialiNonValideException();
    }

    private EsitoTransazione loginConContatori(String email, String password, String dispositivo) {
        TentativiAccesso riga = tentativiService.blocca(email); // 429 se bloccata, senza guardare la password
        var professionista = professionistaRepository.findByEmail(email);
        if (professionista.isEmpty()) {
            passwordEncoder.matches(password, hashFinto);
        }
        if (professionista.isPresent()
                && passwordEncoder.matches(password, professionista.get().getPasswordHash())) {
            Professionista p = professionista.get();
            if (p.isDueFattoriAttivo() && !dispositivoValido(p, dispositivo)) {
                // Password giusta ma manca il secondo fattore: azzera solo gli errori di password,
                // quelli del codice restano (chi conosce la password non deve poterli cancellare).
                riga.setErroriPassword(0);
                return new Risposta(nuovaSfida(p));
            }
            tentativiService.riuscito(riga);
            return new Risposta(LoginResponse.accesso(tokenProfessionista(p), Ruolo.PROFESSIONISTA.name()));
        }
        Optional<LoginResponse> paziente = accessoPaziente(email, password);
        if (paziente.isPresent()) {
            tentativiService.riuscito(riga);
            return new Risposta(paziente.get());
        }
        tentativiService.erroreDiPassword(riga);
        return Rifiuto.ERRORE_PASSWORD;
    }

    private Optional<LoginResponse> accessoPaziente(String email, String password) {
        var paziente = pazienteRepository.findByEmailAndStatoAccount(email, StatoAccountPaziente.ATTIVO);
        if (paziente.isPresent() && paziente.get().getPasswordHash() != null
                && passwordEncoder.matches(password, paziente.get().getPasswordHash())) {
            String token = jwtService.generateToken(paziente.get().getId(), Ruolo.PAZIENTE,
                    paziente.get().getVersioneSessione());
            return Optional.of(LoginResponse.accesso(token, Ruolo.PAZIENTE.name()));
        }
        return Optional.empty();
    }

    private String tokenProfessionista(Professionista p) {
        return jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione());
    }

    /** Valido se l'impronta coincide, è dello stesso professionista e non è scaduto. */
    private boolean dispositivoValido(Professionista p, String dispositivo) {
        if (dispositivo == null || dispositivo.isBlank()) {
            return false;
        }
        return dispositivoRepository.findByImpronta(CodiciRecupero.impronta(dispositivo))
                .filter(d -> d.getProfessionistaId().equals(p.getId()))
                .filter(d -> d.getScadeIl().isAfter(Instant.now()))
                .isPresent();
    }

    /** Una nuova sfida chiude le precedenti dello stesso professionista (spec §5). */
    private LoginResponse nuovaSfida(Professionista p) {
        sfidaRepository.deleteByProfessionistaId(p.getId());
        String token = tokenCasuale();
        Instant scade = Instant.now().plus(DURATA_SFIDA);
        sfidaRepository.save(new SfidaAccesso(CodiciRecupero.impronta(token), p.getId(),
                p.getVersioneSessione(), scade));
        return LoginResponse.sfida(token, scade);
    }

    /** 32 byte casuali; nel database va solo l'impronta SHA-256. */
    private static String tokenCasuale() {
        byte[] byteCasuali = new byte[32];
        RANDOM.nextBytes(byteCasuali);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(byteCasuali);
    }

    public LoginResponse accediConCodice(AccessoCodiceRequest richiesta, String userAgent) {
        boolean haCodice = richiesta.codice() != null && !richiesta.codice().isBlank();
        boolean haRecupero = richiesta.codiceRecupero() != null && !richiesta.codiceRecupero().isBlank();
        if (haCodice == haRecupero) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Indica il codice dell'app oppure un codice di recupero, non entrambi.");
        }
        // Errori di formato: 400 e nessun tentativo contato.
        String codice = null;
        String recupero = null;
        if (haCodice) {
            codice = Totp.normalizzaCodice(richiesta.codice()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il codice deve essere di 6 cifre."));
        } else {
            recupero = CodiciRecupero.normalizza(richiesta.codiceRecupero());
            if (!CodiciRecupero.formatoValido(recupero)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il codice di recupero non è valido.");
            }
        }
        if (!cifraturaDueFattori.disponibile()) {
            throw new SfidaScadutaException(MESSAGGIO_SFIDA_SCADUTA);
        }

        String codiceFinale = codice;
        String recuperoFinale = recupero;
        EsitoTransazione esito;
        try {
            esito = transazione.execute(stato ->
                    accessoConCodice(richiesta, codiceFinale, recuperoFinale, userAgent));
        } catch (ChiaveIllegibileException e) {
            // Transazione annullata: l'errore non conta sui contatori (spec §9, chiave sbagliata a runtime).
            log.error("Segreto del secondo fattore non decifrabile: la chiave non corrisponde a quella dei dati", e);
            throw new ResponseStatusException(HttpStatus.CONFLICT, MESSAGGIO_CHIAVE_ILLEGIBILE);
        }
        if (esito instanceof Risposta r) {
            return r.risposta();
        }
        if (esito instanceof Bloccato b) {
            throw new TroppiTentativiException(b.minuti());
        }
        if (esito == Rifiuto.SFIDA_NON_VALIDA) {
            throw new SfidaScadutaException(MESSAGGIO_SFIDA_SCADUTA);
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Codice non valido.");
    }

    /** Spec §6: blocca professionista e tentativi (in quest'ordine), poi verifica e consuma con UPDATE condizionati. */
    private EsitoTransazione accessoConCodice(AccessoCodiceRequest richiesta, String codice, String recupero,
                                              String userAgent) {
        String improntaSfida = CodiciRecupero.impronta(richiesta.sfida());
        Optional<UUID> idProfessionista = sfidaRepository.professionistaDellaSfida(improntaSfida);
        if (idProfessionista.isEmpty()) {
            return Rifiuto.SFIDA_NON_VALIDA;
        }
        Optional<Professionista> bloccato = professionistaRepository.perVerifica(idProfessionista.get());
        if (bloccato.isEmpty()) {
            return Rifiuto.SFIDA_NON_VALIDA;
        }
        Professionista p = bloccato.get();
        TentativiAccesso riga = tentativiService.blocca(p.getEmail()); // 429 se bloccata

        // Riletta dopo i lock: vede lo stato già confermato da chi ci ha preceduto.
        Optional<SfidaAccesso> trovata = sfidaRepository.findByImpronta(improntaSfida);
        Instant ora = Instant.now();
        if (trovata.isEmpty() || trovata.get().getUsataIl() != null || !trovata.get().getScadeIl().isAfter(ora)
                || trovata.get().getErrori() >= MAX_ERRORI_SFIDA
                || trovata.get().getVersioneSessione() != p.getVersioneSessione()
                || !p.isDueFattoriAttivo()) {
            return Rifiuto.SFIDA_NON_VALIDA;
        }
        SfidaAccesso sfida = trovata.get();

        var esito = verificaSecondoFattore.verifica(p, riga, codice, recupero);
        if (!esito.riuscito()) {
            sfidaRepository.contaErrore(sfida.getId());
            if (riga.getBloccatoFino() != null && riga.getBloccatoFino().isAfter(Instant.now())) {
                sfidaRepository.deleteByProfessionistaId(p.getId()); // il blocco chiude la sfida aperta
                return new Bloccato(TentativiService.minutiRimasti(
                        Duration.between(Instant.now(), riga.getBloccatoFino())));
            }
            return Rifiuto.ERRORE_CODICE;
        }
        if (sfidaRepository.consuma(sfida.getId(), Instant.now(), MAX_ERRORI_SFIDA) != 1) {
            // Seconda difesa: annulla anche il consumo del codice appena fatto.
            throw new SfidaScadutaException(MESSAGGIO_SFIDA_SCADUTA);
        }
        tentativiService.riuscito(riga);

        String dispositivo = null;
        Integer rimasti = null;
        if (esito.mezzo() == VerificaSecondoFattore.Mezzo.RECUPERO) {
            // Con un codice di recupero niente dispositivo ricordato (spec §7).
            rimasti = (int) codiceRecuperoRepository.countByProfessionistaIdAndUsatoIlIsNull(p.getId());
        } else if (richiesta.ricordaDispositivo()) {
            dispositivo = tokenCasuale();
            dispositivoRepository.save(new DispositivoRicordato(CodiciRecupero.impronta(dispositivo), p.getId(),
                    Instant.now().plus(DURATA_DISPOSITIVO), userAgent));
        }
        return new Risposta(new LoginResponse(tokenProfessionista(p), Ruolo.PROFESSIONISTA.name(),
                null, null, null, dispositivo, rimasti));
    }

    @Transactional
    public void richiediResetPassword(String email) {
        professionistaRepository.findByEmail(email).ifPresent(professionista -> {
            tokenAzioneRepository.deleteByTipoAndProfessionistaId(TipoToken.RESET_PASSWORD, professionista.getId());
            TokenAzione token = TokenAzione.perProfessionista(
                    TipoToken.RESET_PASSWORD, professionista.getId(), Duration.ofHours(1));
            tokenAzioneRepository.save(token);
            try {
                emailSender.invia(professionista.getEmail(), "Reimposta la tua password",
                        corpoResetPassword(token.getToken()));
            } catch (Exception e) {
                log.warn("Invio email di reset password fallito per il professionista {}",
                        professionista.getId(), e);
            }
        });

        pazienteRepository.findByEmailAndStatoAccount(email, StatoAccountPaziente.ATTIVO).ifPresent(paziente -> {
            tokenAzioneRepository.deleteByTipoAndPazienteId(TipoToken.RESET_PASSWORD, paziente.getId());
            TokenAzione token = TokenAzione.perPaziente(
                    TipoToken.RESET_PASSWORD, paziente.getId(), Duration.ofHours(1));
            tokenAzioneRepository.save(token);
            try {
                emailSender.invia(paziente.getEmail(), "Reimposta la tua password",
                        corpoResetPassword(token.getToken()));
            } catch (Exception e) {
                log.warn("Invio email di reset password fallito per il paziente {}", paziente.getId(), e);
            }
        });
        // Nessuna eccezione se l'email non esiste: evita di rivelare quali indirizzi sono registrati.
    }

    @Transactional
    public void resetPassword(String token, String nuovaPassword) {
        // Prima il lock sul professionista, poi il token: stesso ordine del cambio password, così i due non vanno in
        // deadlock e il reset non riscrive la riga partendo da dati vecchi.
        tokenAzioneRepository.findByTokenHash(TokenAzione.hash(token))
                .map(TokenAzione::getProfessionistaId)
                .ifPresent(professionistaRepository::perVerifica);

        // Consumo atomico: due richieste con lo stesso token non possono riuscire entrambe (spec §13).
        var proprietario = tokenAzioneRepository.consumaReset(TokenAzione.hash(token))
                .orElseThrow(TokenNonValidoException::new);

        String hash = passwordEncoder.encode(nuovaPassword);
        if (proprietario.getProfessionistaId() != null) {
            Professionista professionista = professionistaRepository.findById(proprietario.getProfessionistaId())
                    .orElseThrow(TokenNonValidoException::new);
            professionista.cambiaPassword(hash);
            // La nuova versione di sessione va scritta subito: se un collegamento Google si sta salvando si aspetta qui,
            // e la sospensione qui sotto lo vede.
            professionistaRepository.saveAndFlush(professionista);
            // Il reset dimentica i dispositivi ricordati e chiude le sfide aperte (spec §8).
            dispositivoRepository.deleteByProfessionistaId(professionista.getId());
            sfidaRepository.deleteByProfessionistaId(professionista.getId());
            eventi.publishEvent(new PasswordReimpostata(professionista.getId()));
        } else {
            Paziente paziente = pazienteRepository.findById(proprietario.getPazienteId())
                    .orElseThrow(TokenNonValidoException::new);
            paziente.cambiaPassword(hash);
            pazienteRepository.save(paziente);
        }
    }

    public MeResponse me(UUID id, Ruolo ruolo) {
        if (ruolo == Ruolo.PROFESSIONISTA) {
            Professionista professionista = professionistaRepository.findById(id)
                    .orElseThrow(CredenzialiNonValideException::new);
            boolean attivo = professionista.isDueFattoriAttivo();
            return new MeResponse(professionista.getId(), professionista.getNome(), professionista.getCognome(),
                    professionista.getEmail(), ruolo.name(), cifraturaDueFattori.disponibile(), attivo,
                    dueFattoriProprieta.obbligatorio(),
                    attivo ? (int) codiceRecuperoRepository.countByProfessionistaIdAndUsatoIlIsNull(id) : 0,
                    professionista.getDueFattoriAttivoDal());
        }
        Paziente paziente = pazienteRepository.findById(id)
                .orElseThrow(CredenzialiNonValideException::new);
        return MeResponse.paziente(paziente.getId(), paziente.getNome(), paziente.getCognome(),
                paziente.getEmail(), ruolo.name());
    }

    private String corpoResetPassword(String token) {
        return "<p>Reimposta la password: <a href=\"" + frontendUrl + "/reset-password?token="
                + token + "\">Reimposta password</a></p>";
    }
}
