package com.hexisnutrition.backend.pazienti;

import com.hexisnutrition.backend.pianialimentari.PianoAlimentare;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/pazienti")
public class PazienteController {

    private static final Set<Integer> GIORNI_PROSSIMA_VISITA_AMMESSI = Set.of(7, 14, 21, 30);

    private final PazienteService pazienteService;

    public PazienteController(PazienteService pazienteService) {
        this.pazienteService = pazienteService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PazienteResponse crea(@AuthenticationPrincipal UUID professionistaId,
                                  @Valid @RequestBody CreaPazienteRequest request) {
        return conProssimaVisita(pazienteService.crea(professionistaId, request));
    }

    private PazienteResponse conProssimaVisita(Paziente paziente) {
        LocalDateTime prossima = pazienteService.prossimaVisitaPerPazienti(List.of(paziente.getId())).get(paziente.getId());
        return PazienteResponse.da(paziente, null, null, null, prossima);
    }

    @GetMapping
    public List<PazienteResponse> lista(@AuthenticationPrincipal UUID professionistaId) {
        List<Paziente> pazienti = pazienteService.listaPerProfessionista(professionistaId);
        Map<UUID, LocalDateTime> prossime = pazienteService.prossimaVisitaPerPazienti(
                pazienti.stream().map(Paziente::getId).toList());
        return pazienti.stream()
                .map(p -> PazienteResponse.da(p, null, null, null, prossime.get(p.getId())))
                .toList();
    }

    @GetMapping("/conteggio-attivi")
    public ConteggioPazientiResponse conteggioAttivi(@AuthenticationPrincipal UUID professionistaId) {
        return new ConteggioPazientiResponse(pazienteService.contaAttivi(professionistaId));
    }

    @GetMapping("/archiviati-da-rivedere")
    public List<ArchiviatoDaRivedereResponse> archiviatiDaRivedere(@AuthenticationPrincipal UUID professionistaId) {
        return pazienteService.archiviatiDaRivedere(professionistaId).stream().map(ArchiviatoDaRivedereResponse::da).toList();
    }

    @GetMapping("/ricerca")
    public PazienteListaPaginataResponse ricerca(
            @AuthenticationPrincipal UUID professionistaId,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int dimensione,
            @RequestParam(defaultValue = "cognome") CampoOrdinamentoPazienti ordinaPer,
            @RequestParam(defaultValue = "asc") DirezioneOrdinamento direzione,
            @RequestParam(required = false) String ricerca,
            @RequestParam(required = false) StatoAccountPaziente statoAccount,
            @RequestParam(required = false) ObiettivoVisita obiettivo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataUltimaVisitaDa,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataUltimaVisitaA,
            @RequestParam(defaultValue = "false") boolean archiviato,
            @RequestParam(required = false) Integer prossimaVisitaEntroGiorni,
            @RequestParam(defaultValue = "false") boolean senzaProssimaVisita,
            @RequestParam(defaultValue = "false") boolean senzaPiano) {
        if (prossimaVisitaEntroGiorni != null && !GIORNI_PROSSIMA_VISITA_AMMESSI.contains(prossimaVisitaEntroGiorni)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prossimaVisitaEntroGiorni ammesso: 7, 14, 21, 30");
        }
        int paginaEffettiva = Math.max(pagina, 0);
        int dimensioneEffettiva = Math.min(Math.max(dimensione, 1), 100);
        Sort.Direction direzioneSort = direzione == DirezioneOrdinamento.desc ? Sort.Direction.DESC : Sort.Direction.ASC;
        // A parità di cognome decide il nome, nello stesso verso.
        Sort ordinamento = ordinaPer == CampoOrdinamentoPazienti.cognome
                ? Sort.by(direzioneSort, "cognome", "nome")
                : Sort.by(direzioneSort, ordinaPer.name());
        Pageable pageable = PageRequest.of(paginaEffettiva, dimensioneEffettiva, ordinamento);
        CriteriRicercaPazienti criteri = new CriteriRicercaPazienti(ricerca, statoAccount, obiettivo,
                dataUltimaVisitaDa, dataUltimaVisitaA, archiviato, prossimaVisitaEntroGiorni, senzaProssimaVisita, senzaPiano);
        Page<Paziente> pagina1 = pazienteService.cerca(professionistaId, criteri, pageable);
        List<UUID> idPagina = pagina1.getContent().stream().map(Paziente::getId).toList();
        Map<UUID, Visita> ultimeVisite = pazienteService.ultimeVisitePerPazienti(idPagina);
        Map<UUID, PianoAlimentare> ultimiPiani = pazienteService.ultimiPianiPerPazienti(idPagina);
        Map<UUID, LocalDate> dataInizioObiettivo = pazienteService.dataInizioObiettivoPerPazienti(idPagina);
        Map<UUID, LocalDateTime> prossimeVisite = pazienteService.prossimaVisitaPerPazienti(idPagina);
        return PazienteListaPaginataResponse.da(pagina1, ultimeVisite, ultimiPiani, dataInizioObiettivo, prossimeVisite);
    }

    @GetMapping("/{id}")
    public PazienteResponse dettaglio(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        // Stessi campi calcolati della ricerca (obiettivo, ultimo piano, prossima visita): la Dashboard li usa
        // per il contesto delle prossime visite. Prima qui erano sempre null tranne la prossima visita.
        Paziente paziente = pazienteService.dettaglio(professionistaId, id);
        List<UUID> ids = List.of(paziente.getId());
        return PazienteResponse.da(paziente,
                pazienteService.ultimeVisitePerPazienti(ids).get(paziente.getId()),
                pazienteService.ultimiPianiPerPazienti(ids).get(paziente.getId()),
                pazienteService.dataInizioObiettivoPerPazienti(ids).get(paziente.getId()),
                pazienteService.prossimaVisitaPerPazienti(ids).get(paziente.getId()));
    }

    @PutMapping("/{id}")
    public PazienteResponse aggiorna(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id,
                                      @Valid @RequestBody AggiornaPazienteRequest request) {
        return conProssimaVisita(pazienteService.aggiorna(professionistaId, id, request));
    }

    @GetMapping("/{id}/visite")
    public List<VisitaResponse> visite(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        return pazienteService.visite(professionistaId, id);
    }

    @GetMapping("/{id}/visite/storico")
    public VisiteStoricoPaginaResponse storicoVisite(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id,
                                                      @RequestParam(defaultValue = "0") int pagina,
                                                      @RequestParam(defaultValue = "5") int dimensione) {
        return pazienteService.storicoVisite(professionistaId, id, Math.max(pagina, 0), Math.min(Math.max(dimensione, 1), 100));
    }

    @PostMapping("/{id}/visite")
    @ResponseStatus(HttpStatus.CREATED)
    public VisitaResponse creaVisita(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id,
                                      @Valid @RequestBody VisitaRequest request,
                                      @RequestParam(required = false) UUID appuntamentoId) {
        return pazienteService.creaVisita(professionistaId, id, request, appuntamentoId);
    }

    @GetMapping("/{id}/visite/{visitaId}")
    public VisitaResponse dettaglioVisita(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id,
                                           @PathVariable UUID visitaId) {
        return pazienteService.visitaSingola(professionistaId, id, visitaId);
    }

    @PutMapping("/{id}/visite/{visitaId}")
    public VisitaResponse aggiornaVisita(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id,
                                          @PathVariable UUID visitaId, @Valid @RequestBody VisitaRequest request) {
        return pazienteService.aggiornaVisita(professionistaId, id, visitaId, request);
    }

    @DeleteMapping("/{id}/visite/{visitaId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminaVisita(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id,
                               @PathVariable UUID visitaId) {
        pazienteService.eliminaVisita(professionistaId, id, visitaId);
    }

    @PostMapping("/{id}/invito")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void invita(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        pazienteService.invita(professionistaId, id);
    }

    @PostMapping("/{id}/archivia")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archivia(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        pazienteService.archivia(professionistaId, id);
    }

    @PostMapping("/{id}/conserva")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void conserva(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        pazienteService.conserva(professionistaId, id);
    }

    @DeleteMapping("/{id}/conserva")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void annullaConserva(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        pazienteService.annullaConserva(professionistaId, id);
    }

    @PostMapping("/{id}/de-archivia")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deArchivia(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        pazienteService.deArchivia(professionistaId, id);
    }
}
