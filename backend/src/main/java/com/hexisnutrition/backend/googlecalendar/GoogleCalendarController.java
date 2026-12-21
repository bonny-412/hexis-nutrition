package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/google-calendar")
public class GoogleCalendarController {

    private final GoogleCollegamentoService service;
    private final GoogleCalendarProperties properties;

    private final GoogleAvvisoRepository avvisoRepository;
    private final JwtService jwtService;

    public GoogleCalendarController(GoogleCollegamentoService service, GoogleCalendarProperties properties,
                                    GoogleAvvisoRepository avvisoRepository, JwtService jwtService) {
        this.service = service;
        this.properties = properties;
        this.avvisoRepository = avvisoRepository;
        this.jwtService = jwtService;
    }

    @GetMapping
    public StatoGoogleCalendarResponse stato(@AuthenticationPrincipal UUID professionistaId) {
        return service.stato(professionistaId);
    }

    @PostMapping("/collega")
    public GoogleCollegamentoService.AvvioCollegamento collega(@AuthenticationPrincipal UUID professionistaId,
                                                               HttpServletRequest http) {
        richiediAttiva();
        return service.avviaCollegamento(professionistaId, versioneSessioneDelToken(http));
    }

    public record ConfermaRequest(@NotBlank @Size(max = 100) String legame,
                                  @NotBlank @Size(max = 100) String ritorno) {
    }

    public record ConfermaResponse(EsitoCollegamento esito) {
    }

    /** Autenticata: lo scambio del codice avviene qui, solo se il legame è quello della scheda che ha avviato e
     * il ritorno quello del browser che ha dato il consenso. */
    @PostMapping("/conferma")
    public ConfermaResponse conferma(@AuthenticationPrincipal UUID professionistaId,
                                     @Valid @RequestBody ConfermaRequest richiesta, HttpServletRequest http) {
        richiediAttiva();
        return new ConfermaResponse(service.confermaCollegamento(professionistaId, richiesta.legame(), richiesta.ritorno(),
                versioneSessioneDelToken(http)));
    }

    /** Il claim {@code sv} del JWT già verificato dal filtro (assente nei token vecchi: versione 0). */
    private int versioneSessioneDelToken(HttpServletRequest http) {
        String header = http.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        Integer versione = jwtService.parseToken(header.substring(7)).getPayload()
                .get(JwtService.CLAIM_VERSIONE_SESSIONE, Integer.class);
        return versione == null ? 0 : versione;
    }

    /** Pubblico: ci arriva il browser dopo il consenso su Google. Registra solo l'esito, mai dettagli nell'URL. */
    @GetMapping("/ritorno")
    public ResponseEntity<Void> ritorno(@RequestParam(required = false) String code,
                                        @RequestParam(required = false) String state,
                                        @RequestParam(required = false) String error) {
        richiediAttiva();
        String url = service.registraRitorno(code, state, error);
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, URI.create(url).toString()).build();
    }

    /** Dopo il reset della password: conferma l'account di destinazione e riattiva l'invio. */
    @PostMapping("/conferma-account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confermaAccount(@AuthenticationPrincipal UUID professionistaId, HttpServletRequest http) {
        richiediAttiva();
        service.confermaAccount(professionistaId, versioneSessioneDelToken(http));
    }

    public record DettagliRequest(@NotNull DettagliGoogle dettagli) {
    }

    /** Livello di dettaglio degli eventi su Google; 409 se il collegamento non è attivo. */
    @PatchMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void impostaDettagli(@AuthenticationPrincipal UUID professionistaId,
                                @Valid @RequestBody DettagliRequest richiesta) {
        richiediAttiva();
        service.impostaDettagli(professionistaId, richiesta.dettagli());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void scollega(@AuthenticationPrincipal UUID professionistaId) {
        richiediAttiva();
        service.scollega(professionistaId);
    }

    public record AvvisiLettiRequest(@NotNull @Size(max = 200) List<@NotNull UUID> ids) {
    }

    @GetMapping("/avvisi")
    public List<AvvisoGoogleResponse> avvisi(@AuthenticationPrincipal UUID professionistaId) {
        richiediAttiva();
        return avvisoRepository.findAllByProfessionistaIdAndLettoIlIsNullOrderByCreatoIlDesc(professionistaId).stream()
                .map(AvvisoGoogleResponse::da).toList();
    }

    @PostMapping("/avvisi/letti")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void avvisiLetti(@AuthenticationPrincipal UUID professionistaId,
                            @Valid @RequestBody AvvisiLettiRequest richiesta) {
        richiediAttiva();
        if (richiesta.ids().isEmpty()) {
            return;
        }
        avvisoRepository.segnaLetti(professionistaId, richiesta.ids(), Instant.now());
    }

    private void richiediAttiva() {
        if (!properties.attiva()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
