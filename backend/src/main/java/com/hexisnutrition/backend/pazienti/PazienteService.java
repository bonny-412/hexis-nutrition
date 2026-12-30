package com.hexisnutrition.backend.pazienti;

import com.hexisnutrition.backend.agenda.AgendaTempo;
import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.AppuntamentoNonTrovatoException;
import com.hexisnutrition.backend.agenda.AppuntamentoNonValidoException;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.email.EmailSender;
import com.hexisnutrition.backend.googlecalendar.GoogleAvvisoRepository;
import com.hexisnutrition.backend.googlecalendar.GoogleCalendarAllineamento;
import com.hexisnutrition.backend.inviti.EmailGiaInUsoException;
import com.hexisnutrition.backend.inviti.TipoToken;
import com.hexisnutrition.backend.inviti.TokenAzione;
import com.hexisnutrition.backend.inviti.TokenAzioneRepository;
import com.hexisnutrition.backend.inviti.TokenNonValidoException;
import com.hexisnutrition.backend.pianialimentari.CalcolatoreTdee;
import com.hexisnutrition.backend.pianialimentari.FormulaBmr;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentare;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentareRepository;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PazienteService {

    private static final Logger log = LoggerFactory.getLogger(PazienteService.class);

    // Campi di ordinamento non presenti come colonna su Paziente (derivati da tabelle collegate,
    // popolati in batch solo per la pagina corrente — vedi ultimeVisitePerPazienti/
    // ultimiPianiPerPazienti): non ordinabili a livello di query con Specification+Pageable,
    // gestiti a parte in cerca() caricando l'intero risultato e ordinandolo in Java.
    private static final Set<CampoOrdinamentoPazienti> ORDINAMENTI_DERIVATI =
            Set.of(CampoOrdinamentoPazienti.dataUltimaVisita, CampoOrdinamentoPazienti.piano);

    private final PazienteRepository pazienteRepository;
    private final VisitaRepository visitaRepository;
    private final PianoAlimentareRepository pianoAlimentareRepository;
    private final ProfessionistaRepository professionistaRepository;
    private final TokenAzioneRepository tokenAzioneRepository;
    private final EmailSender emailSender;
    private final PasswordEncoder passwordEncoder;
    private final PlicometriaService plicometriaService;
    private final PlicometriaRepository plicometriaRepository;
    private final BiaRepository biaRepository;
    private final AppuntamentoRepository appuntamentoRepository;
    private final GoogleCalendarAllineamento googleAllineamento;
    private final GoogleAvvisoRepository googleAvvisoRepository;
    private final CalcolatoreTdee calcolatoreTdee;

    public PazienteService(PazienteRepository pazienteRepository,
                            VisitaRepository visitaRepository,
                            PianoAlimentareRepository pianoAlimentareRepository,
                            ProfessionistaRepository professionistaRepository,
                            TokenAzioneRepository tokenAzioneRepository,
                            EmailSender emailSender,
                            PasswordEncoder passwordEncoder,
                            PlicometriaService plicometriaService,
                            PlicometriaRepository plicometriaRepository,
                            BiaRepository biaRepository,
                            AppuntamentoRepository appuntamentoRepository,
                            GoogleCalendarAllineamento googleAllineamento,
                            GoogleAvvisoRepository googleAvvisoRepository,
                            CalcolatoreTdee calcolatoreTdee) {
        this.googleAvvisoRepository = googleAvvisoRepository;
        this.calcolatoreTdee = calcolatoreTdee;
        this.googleAllineamento = googleAllineamento;
        this.appuntamentoRepository = appuntamentoRepository;
        this.pazienteRepository = pazienteRepository;
        this.visitaRepository = visitaRepository;
        this.pianoAlimentareRepository = pianoAlimentareRepository;
        this.professionistaRepository = professionistaRepository;
        this.tokenAzioneRepository = tokenAzioneRepository;
        this.emailSender = emailSender;
        this.passwordEncoder = passwordEncoder;
        this.plicometriaService = plicometriaService;
        this.plicometriaRepository = plicometriaRepository;
        this.biaRepository = biaRepository;
    }

    @Transactional
    public Paziente crea(UUID professionistaId, CreaPazienteRequest request) {
        Paziente paziente = new Paziente(professionistaId, request.nome(), request.cognome(), request.codiceFiscale(), request.email(),
                request.telefono(), request.dataNascita(), request.sesso(), request.lavoro(), request.stileDiVita(),
                request.note());
        paziente.setCellulare(request.cellulare());
        paziente.setMedicoRiferimento(request.medicoRiferimento());
        paziente.setTrattamenti(request.trattamenti());
        pazienteRepository.save(paziente);

        VisitaRequest v = request.visita();
        Visita visita = new Visita(paziente.getId(), v.dataVisita(), v.altezzaCm(), v.pesoKg(),
                v.circonferenzaVitaCm(), v.circonferenzaFianchiCm(), v.circonferenzaAddomeCm(),
                v.circonferenzaBraccioRilassatoCm(), v.circonferenzaCosciaCm(), v.circonferenzaPolpaccioCm(),
                v.circonferenzaToraceCm(), v.circonferenzaBraccioContrattoCm(),
                v.note(), v.obiettivo());
        applicaParteDominante(visita, v);
        VisitaCalcoli.applica(visita);
        visitaRepository.save(visita);
        plicometriaService.elabora(paziente, visita, v.plicometria());
        salvaBia(visita, v.bia());
        calcolaTdee(paziente, visita);

        return paziente;
    }

    /** Serializza le scritture sull'agenda del professionista con la lettura da Google (ordine dei lock: advisory prima). */
    private void bloccaAgenda(UUID professionistaId) {
        appuntamentoRepository.bloccaAgenda("agenda:" + professionistaId);
    }

    @Transactional
    public Paziente aggiorna(UUID professionistaId, UUID pazienteId, AggiornaPazienteRequest request) {
        bloccaAgenda(professionistaId);
        Paziente paziente = dettaglio(professionistaId, pazienteId);
        boolean nomeCambiato = !Objects.equals(paziente.getNome(), request.nome())
                || !Objects.equals(paziente.getCognome(), request.cognome());
        boolean tdeeDaCorreggere = paziente.getSesso() != request.sesso()
                || !Objects.equals(paziente.getDataNascita(), request.dataNascita());
        paziente.setNome(request.nome());
        paziente.setCognome(request.cognome());
        paziente.setCodiceFiscale(request.codiceFiscale());
        paziente.setEmail(request.email());
        paziente.setTelefono(request.telefono());
        paziente.setDataNascita(request.dataNascita());
        paziente.setSesso(request.sesso());
        paziente.setLavoro(request.lavoro());
        paziente.setCellulare(request.cellulare());
        paziente.setMedicoRiferimento(request.medicoRiferimento());
        paziente.setTrattamenti(request.trattamenti());
        paziente.setStileDiVita(request.stileDiVita());
        paziente.setNote(request.note());
        Paziente salvato = pazienteRepository.save(paziente);
        if (tdeeDaCorreggere) {
            visitaRepository.findAllByPazienteId(pazienteId).stream()
                    .filter(v -> v.getFormulaBmr() == FormulaBmr.MIFFLIN_ST_JEOR)
                    .forEach(v -> v.setTdee(calcolatoreTdee.correggi(salvato, v)));
        }
        if (nomeCambiato) {
            googleAllineamento.segnaTutti(professionistaId, appuntamentoRepository
                    .idDaOggiNonAnnullatiDelPaziente(pazienteId, AgendaTempo.adesso().toLocalDate()));
        }
        return salvato;
    }

    public List<Paziente> listaPerProfessionista(UUID professionistaId) {
        return pazienteRepository.findAllByProfessionistaId(professionistaId);
    }

    /** Pazienti non archiviati, a prescindere dallo stato dell'account (l'invito all'app è facoltativo): il numero mostrato nella dashboard. */
    public long contaAttivi(UUID professionistaId) {
        return pazienteRepository.countByProfessionistaIdAndArchiviato(professionistaId, false);
    }

    /** Ultima visita (per data) di ciascun paziente tra gli id passati, in un'unica query. */
    public Map<UUID, Visita> ultimeVisitePerPazienti(List<UUID> pazienteIds) {
        if (pazienteIds.isEmpty()) {
            return Map.of();
        }
        return visitaRepository.findAllByPazienteIdIn(pazienteIds).stream()
                .collect(Collectors.toMap(Visita::getPazienteId, v -> v,
                        (v1, v2) -> Visita.ORDINE_CRONOLOGICO.compare(v1, v2) > 0 ? v1 : v2));
    }

    /**
     * Data della prima visita (in ordine cronologico, partendo dall'ultima e risalendo) con lo
     * stesso obiettivo dell'ultima visita di ciascun paziente — cioè da quando è impostato
     * l'obiettivo attuale, non semplicemente la data dell'ultima visita. Se l'obiettivo è
     * cambiato all'ultima visita rispetto alla precedente, coincide con la data dell'ultima
     * visita stessa. Una sola query per tutti i pazienti passati (nessuna per paziente).
     */
    public Map<UUID, LocalDate> dataInizioObiettivoPerPazienti(List<UUID> pazienteIds) {
        if (pazienteIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<Visita>> visitePerPaziente = visitaRepository.findAllByPazienteIdIn(pazienteIds).stream()
                .collect(Collectors.groupingBy(Visita::getPazienteId));

        Map<UUID, LocalDate> risultato = new HashMap<>();
        for (Map.Entry<UUID, List<Visita>> voce : visitePerPaziente.entrySet()) {
            List<Visita> visiteOrdinate = voce.getValue().stream()
                    .sorted(Visita.ORDINE_CRONOLOGICO)
                    .toList();
            Visita ultima = visiteOrdinate.get(visiteOrdinate.size() - 1);
            LocalDate dataInizio = ultima.getDataVisita();
            for (int i = visiteOrdinate.size() - 2; i >= 0; i--) {
                if (visiteOrdinate.get(i).getObiettivo() != ultima.getObiettivo()) {
                    break;
                }
                dataInizio = visiteOrdinate.get(i).getDataVisita();
            }
            risultato.put(voce.getKey(), dataInizio);
        }
        return risultato;
    }

    /**
     * Visita PROGRAMMATA più vicina (da adesso, fuso dell'agenda) di ciascun paziente tra gli id
     * passati, in un'unica query. I pazienti senza visite future non compaiono nella mappa.
     */
    public Map<UUID, LocalDateTime> prossimaVisitaPerPazienti(List<UUID> pazienteIds) {
        if (pazienteIds.isEmpty()) {
            return Map.of();
        }
        LocalDateTime adesso = AgendaTempo.adesso();
        return appuntamentoRepository.findAllByPazienteIdInAndStatoAndDataGreaterThanEqual(
                        pazienteIds, StatoAppuntamento.PROGRAMMATA, adesso.toLocalDate()).stream()
                .filter(a -> a.getTipo().isVisita() && a.getOraInizio() != null)
                .map(a -> Map.entry(a.getPazienteId(), a.getData().atTime(a.getOraInizio())))
                .filter(e -> !e.getValue().isBefore(adesso))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                        (d1, d2) -> d1.isBefore(d2) ? d1 : d2));
    }

    /**
     * Piano più di recente creazione di ciascun paziente tra gli id passati, in un'unica query
     * — qualunque sia il suo stato (bozza/attivo/scaduto/terminato), non solo quello attivo.
     */
    public Map<UUID, PianoAlimentare> ultimiPianiPerPazienti(List<UUID> pazienteIds) {
        if (pazienteIds.isEmpty()) {
            return Map.of();
        }
        return pianoAlimentareRepository.findAllByPazienteIdIn(pazienteIds).stream()
                .collect(Collectors.toMap(PianoAlimentare::getPazienteId, p -> p,
                        (p1, p2) -> p1.getCreatoIl().isAfter(p2.getCreatoIl()) ? p1 : p2));
    }

    public Page<Paziente> cerca(UUID professionistaId, CriteriRicercaPazienti criteri, Pageable pageable) {
        List<Specification<Paziente>> specifiche = new ArrayList<>();
        specifiche.add(PazienteSpecifications.delProfessionista(professionistaId));
        specifiche.add(PazienteSpecifications.conArchiviato(criteri.archiviato()));
        if (criteri.ricerca() != null && !criteri.ricerca().isBlank()) {
            specifiche.add(PazienteSpecifications.conRicerca(criteri.ricerca()));
        }
        if (criteri.statoAccount() != null) {
            specifiche.add(PazienteSpecifications.conStatoAccount(criteri.statoAccount()));
        }
        if (criteri.obiettivo() != null) {
            specifiche.add(PazienteSpecifications.conObiettivoUltimaVisita(criteri.obiettivo()));
        }
        if (criteri.dataUltimaVisitaDa() != null || criteri.dataUltimaVisitaA() != null) {
            specifiche.add(PazienteSpecifications.conDataUltimaVisitaTra(criteri.dataUltimaVisitaDa(), criteri.dataUltimaVisitaA()));
        }
        if (criteri.prossimaVisitaEntroGiorni() != null) {
            specifiche.add(PazienteSpecifications.conProssimaVisitaEntro(criteri.prossimaVisitaEntroGiorni()));
        }
        if (criteri.senzaProssimaVisita()) {
            specifiche.add(PazienteSpecifications.senzaProssimaVisita());
        }
        if (criteri.senzaPiano()) {
            specifiche.add(PazienteSpecifications.senzaPianoInCorso());
        }
        Specification<Paziente> specifica = Specification.allOf(specifiche);

        Sort.Order ordinePrincipale = pageable.getSort().stream().findFirst().orElse(null);
        if (ordinePrincipale != null && ORDINAMENTI_DERIVATI.contains(CampoOrdinamentoPazienti.valueOf(ordinePrincipale.getProperty()))) {
            return cercaConOrdinamentoDerivato(specifica, pageable, ordinePrincipale);
        }
        return pazienteRepository.findAll(specifica, pageable);
    }

    /**
     * Ramo per dataUltimaVisita/piano (vedi ORDINAMENTI_DERIVATI): non essendo colonne di
     * Paziente non sono esprimibili in un Sort passato a Specification+Pageable, quindi si
     * carica l'intero risultato filtrato, si ordina in Java e si pagina manualmente. Accettabile
     * per il volume di pazienti per professionista di questo dominio (uno studio, non pensato
     * per migliaia di pazienti): evita una query nativa con subquery correlate solo per due
     * colonne derivate usate raramente come criterio di ordinamento.
     */
    private Page<Paziente> cercaConOrdinamentoDerivato(Specification<Paziente> specifica, Pageable pageable,
            Sort.Order ordine) {
        List<Paziente> tutti = pazienteRepository.findAll(specifica);
        List<UUID> tuttiGliId = tutti.stream().map(Paziente::getId).toList();
        boolean desc = ordine.getDirection() == Sort.Direction.DESC;

        Comparator<Paziente> comparatore;
        if (ordine.getProperty().equals(CampoOrdinamentoPazienti.dataUltimaVisita.name())) {
            Map<UUID, Visita> ultimeVisite = ultimeVisitePerPazienti(tuttiGliId);
            comparatore = comparatoreConNullUltimo(
                    p -> Optional.ofNullable(ultimeVisite.get(p.getId())).map(Visita::getDataVisita).orElse(null), desc);
        } else {
            Map<UUID, PianoAlimentare> ultimiPiani = ultimiPianiPerPazienti(tuttiGliId);
            comparatore = comparatoreConNullUltimo(
                    p -> Optional.ofNullable(ultimiPiani.get(p.getId())).map(PianoAlimentare::getNome).orElse(null), desc);
        }
        List<Paziente> ordinati = tutti.stream().sorted(comparatore).toList();

        int totale = ordinati.size();
        int daIndice = Math.min((int) pageable.getOffset(), totale);
        int aIndice = Math.min(daIndice + pageable.getPageSize(), totale);
        return new PageImpl<>(ordinati.subList(daIndice, aIndice), pageable, totale);
    }

    /** I pazienti senza il valore (nessuna visita / nessun piano) vanno sempre in fondo, a prescindere dalla direzione. */
    private <T extends Comparable<T>> Comparator<Paziente> comparatoreConNullUltimo(Function<Paziente, T> chiave, boolean desc) {
        Comparator<T> base = desc ? Comparator.<T>naturalOrder().reversed() : Comparator.naturalOrder();
        return Comparator.comparing(chiave, Comparator.nullsLast(base));
    }

    public Paziente dettaglio(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = pazienteRepository.findById(pazienteId)
                .orElseThrow(PazienteNonTrovatoException::new);
        if (!paziente.getProfessionistaId().equals(professionistaId)) {
            throw new PazienteNonTrovatoException();
        }
        return paziente;
    }

    public List<VisitaResponse> visite(UUID professionistaId, UUID pazienteId) {
        dettaglio(professionistaId, pazienteId);
        List<Visita> visite = visitaRepository.findAllByPazienteIdOrderByDataVisitaAscCreatoIlAsc(pazienteId);
        Map<UUID, Bia> bia = biaPerVisita(visite);
        return visite.stream()
                .map(v -> VisitaResponse.da(v, plicometriaRepository.findByVisitaId(v.getId()).orElse(null), bia.get(v.getId())))
                .toList();
    }

    /** Storico visite paginato, dalla più recente: posizione e variazioni sono calcolate qui perché dipendono dalla visita precedente, anche se fuori pagina. */
    public VisiteStoricoPaginaResponse storicoVisite(UUID professionistaId, UUID pazienteId, int pagina, int dimensione) {
        dettaglio(professionistaId, pazienteId);
        Page<Visita> risultati = visitaRepository.findAllByPazienteId(pazienteId,
                PageRequest.of(pagina, dimensione, Sort.by(Sort.Direction.DESC, "dataVisita", "creatoIl")));
        List<Visita> visite = risultati.getContent();
        Map<UUID, Plicometria> plicometrie = new HashMap<>();
        visite.forEach(v -> plicometriaRepository.findByVisitaId(v.getId()).ifPresent(p -> plicometrie.put(v.getId(), p)));
        Map<UUID, Bia> bia = biaPerVisita(visite);

        Visita precedenteDellUltima = visite.isEmpty() ? null
                : visitaRepository.precedentiDi(pazienteId, visite.get(visite.size() - 1).getDataVisita(),
                        visite.get(visite.size() - 1).getCreatoIl(),
                        PageRequest.of(0, 1)).stream().findFirst().orElse(null);
        Plicometria plicometriaPrecedenteDellUltima = precedenteDellUltima == null ? null
                : plicometriaRepository.findByVisitaId(precedenteDellUltima.getId()).orElse(null);

        List<VisitaStoricoResponse> contenuto = new java.util.ArrayList<>();
        for (int i = 0; i < visite.size(); i++) {
            Visita visita = visite.get(i);
            Visita precedente = i + 1 < visite.size() ? visite.get(i + 1) : precedenteDellUltima;
            Plicometria plicometria = plicometrie.get(visita.getId());
            Plicometria plicometriaPrecedente = precedente == null ? null
                    : i + 1 < visite.size() ? plicometrie.get(precedente.getId()) : plicometriaPrecedenteDellUltima;
            BigDecimal deltaPeso = precedente == null ? null : visita.getPesoKg().subtract(precedente.getPesoKg());
            BigDecimal deltaGrasso = plicometria != null && plicometriaPrecedente != null
                    ? plicometria.getPercentualeGrasso().subtract(plicometriaPrecedente.getPercentualeGrasso())
                    : null;
            contenuto.add(new VisitaStoricoResponse(VisitaResponse.da(visita, plicometria, bia.get(visita.getId())),
                    risultati.getNumber() * risultati.getSize() + i, deltaPeso, deltaGrasso));
        }
        return new VisiteStoricoPaginaResponse(contenuto, risultati.getNumber(), risultati.getSize(),
                risultati.getTotalElements(), risultati.getTotalPages());
    }

    private Visita visitaDelPaziente(UUID pazienteId, UUID visitaId) {
        Visita visita = visitaRepository.findById(visitaId).orElseThrow(VisitaNonTrovataException::new);
        if (!visita.getPazienteId().equals(pazienteId)) {
            throw new VisitaNonTrovataException();
        }
        return visita;
    }

    public VisitaResponse visitaSingola(UUID professionistaId, UUID pazienteId, UUID visitaId) {
        dettaglio(professionistaId, pazienteId);
        Visita visita = visitaDelPaziente(pazienteId, visitaId);
        return risposta(visita);
    }

    private VisitaResponse risposta(Visita visita) {
        return VisitaResponse.da(visita,
                plicometriaRepository.findByVisitaId(visita.getId()).orElse(null),
                biaRepository.findByVisitaId(visita.getId()).orElse(null));
    }

    /** BIA delle visite passate, in un'unica query. */
    private Map<UUID, Bia> biaPerVisita(List<Visita> visite) {
        if (visite.isEmpty()) {
            return Map.of();
        }
        return biaRepository.findByVisitaIdIn(visite.stream().map(Visita::getId).toList()).stream()
                .collect(Collectors.toMap(Bia::getVisitaId, Function.identity()));
    }

    /** Da chiamare dopo aver salvato plicometria e BIA, da cui il calcolo dipende. */
    private void calcolaTdee(Paziente paziente, Visita visita) {
        visita.setTdee(calcolatoreTdee.calcola(paziente, visita,
                plicometriaRepository.findByVisitaId(visita.getId()).orElse(null),
                biaRepository.findByVisitaId(visita.getId()).orElse(null)).orElse(null));
    }

    private void salvaBia(Visita visita, BiaRequest request) {
        if (request != null) {
            biaRepository.save(new Bia(visita.getId(), request));
        }
    }

    private static void applicaParteDominante(Visita visita, VisitaRequest richiesta) {
        visita.setParteDominante(richiesta.parteDominante());
        visita.setCirconferenzaBraccioRilassatoDominanteCm(richiesta.circonferenzaBraccioRilassatoDominanteCm());
        visita.setCirconferenzaBraccioContrattoDominanteCm(richiesta.circonferenzaBraccioContrattoDominanteCm());
        visita.setCirconferenzaCosciaDominanteCm(richiesta.circonferenzaCosciaDominanteCm());
        visita.setCirconferenzaPolpaccioDominanteCm(richiesta.circonferenzaPolpaccioDominanteCm());
    }

    @Transactional
    public VisitaResponse creaVisita(UUID professionistaId, UUID pazienteId, VisitaRequest request) {
        return creaVisita(professionistaId, pazienteId, request, null);
    }

    @Transactional
    public VisitaResponse creaVisita(UUID professionistaId, UUID pazienteId, VisitaRequest request, UUID appuntamentoId) {
        if (appuntamentoId != null) {
            bloccaAgenda(professionistaId);
        }
        Paziente paziente = nonArchiviato(professionistaId, pazienteId);

        Appuntamento appuntamento = null;
        if (appuntamentoId != null) {
            appuntamento = appuntamentoRepository.findById(appuntamentoId)
                    .filter(a -> a.getProfessionistaId().equals(professionistaId))
                    .orElseThrow(AppuntamentoNonTrovatoException::new);
            if (!pazienteId.equals(appuntamento.getPazienteId())) {
                throw new AppuntamentoNonValidoException("L'appuntamento non appartiene a questo paziente");
            }
            if (!appuntamento.getTipo().isVisita()) {
                throw new AppuntamentoNonValidoException("L'appuntamento non è una visita");
            }
            if (appuntamento.getStato() != StatoAppuntamento.PROGRAMMATA) {
                throw new AppuntamentoNonValidoException("L'appuntamento non è in programma");
            }
        }

        Visita visita = new Visita(paziente.getId(), request.dataVisita(), request.altezzaCm(), request.pesoKg(),
                request.circonferenzaVitaCm(), request.circonferenzaFianchiCm(), request.circonferenzaAddomeCm(),
                request.circonferenzaBraccioRilassatoCm(), request.circonferenzaCosciaCm(), request.circonferenzaPolpaccioCm(),
                request.circonferenzaToraceCm(), request.circonferenzaBraccioContrattoCm(),
                request.note(), request.obiettivo());
        applicaParteDominante(visita, request);
        VisitaCalcoli.applica(visita);
        visitaRepository.save(visita);
        plicometriaService.elabora(paziente, visita, request.plicometria());
        salvaBia(visita, request.bia());
        calcolaTdee(paziente, visita);
        visitaRepository.save(visita);

        if (appuntamento != null) {
            appuntamento.concludi(visita.getId());
            appuntamentoRepository.save(appuntamento);
        }

        return risposta(visita);
    }

    @Transactional
    public VisitaResponse aggiornaVisita(UUID professionistaId, UUID pazienteId, UUID visitaId, VisitaRequest request) {
        Paziente paziente = nonArchiviato(professionistaId, pazienteId);
        Visita visita = visitaDelPaziente(pazienteId, visitaId);

        visita.setDataVisita(request.dataVisita());
        visita.setAltezzaCm(request.altezzaCm());
        visita.setPesoKg(request.pesoKg());
        visita.setCirconferenzaVitaCm(request.circonferenzaVitaCm());
        visita.setCirconferenzaFianchiCm(request.circonferenzaFianchiCm());
        visita.setCirconferenzaAddomeCm(request.circonferenzaAddomeCm());
        visita.setCirconferenzaBraccioRilassatoCm(request.circonferenzaBraccioRilassatoCm());
        visita.setCirconferenzaCosciaCm(request.circonferenzaCosciaCm());
        visita.setCirconferenzaPolpaccioCm(request.circonferenzaPolpaccioCm());
        visita.setCirconferenzaToraceCm(request.circonferenzaToraceCm());
        visita.setCirconferenzaBraccioContrattoCm(request.circonferenzaBraccioContrattoCm());
        visita.setNote(request.note());
        visita.setObiettivo(request.obiettivo());
        applicaParteDominante(visita, request);

        visita.setWhr(null);
        visita.setWhtr(null);
        visita.setMamcCm(null);
        VisitaCalcoli.applica(visita);

        plicometriaRepository.deleteByVisitaId(visita.getId());
        biaRepository.deleteByVisitaId(visita.getId());
        plicometriaRepository.flush();
        visitaRepository.save(visita);
        plicometriaService.elabora(paziente, visita, request.plicometria());
        salvaBia(visita, request.bia());
        calcolaTdee(paziente, visita);
        visitaRepository.save(visita);

        return risposta(visita);
    }

    /** Come piani, inviti e appuntamenti: le visite di un paziente archiviato si leggono soltanto. */
    private Paziente nonArchiviato(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = dettaglio(professionistaId, pazienteId);
        if (paziente.isArchiviato()) {
            throw new PazienteArchiviatoException();
        }
        return paziente;
    }

    @Transactional
    public void eliminaVisita(UUID professionistaId, UUID pazienteId, UUID visitaId) {
        nonArchiviato(professionistaId, pazienteId);
        Visita visita = visitaDelPaziente(pazienteId, visitaId);
        plicometriaRepository.deleteByVisitaId(visita.getId());
        biaRepository.deleteByVisitaId(visita.getId());
        visitaRepository.delete(visita);
    }

    @Transactional
    public void invita(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = dettaglio(professionistaId, pazienteId);
        if (paziente.isArchiviato()) {
            throw new PazienteArchiviatoException();
        }
        if (paziente.getStatoAccount() == StatoAccountPaziente.ATTIVO) {
            throw new PazienteGiaAttivoException();
        }
        TokenAzione token = TokenAzione.perPaziente(TipoToken.INVITO, paziente.getId(), Duration.ofDays(7));
        tokenAzioneRepository.save(token);
        paziente.setStatoAccount(StatoAccountPaziente.INVITATO);
        pazienteRepository.save(paziente);
        try {
            emailSender.invia(paziente.getEmail(), "Sei stato invitato su Hexis Nutrition",
                    "<p>Attiva il tuo account: <a href=\"https://app.hexisnutrition.example/attiva?token="
                            + token.getToken() + "\">Attiva account</a></p>");
        } catch (RestClientException e) {
            log.warn("Invio email di invito fallito per il paziente {}", paziente.getId(), e);
            throw new InvioEmailFallitoException(e);
        }
    }

    @Transactional
    public void archivia(UUID professionistaId, UUID pazienteId) {
        bloccaAgenda(professionistaId);
        Paziente paziente = dettaglio(professionistaId, pazienteId);
        paziente.setArchiviato(true);
        pazienteRepository.save(paziente);
        LocalDateTime adesso = AgendaTempo.adesso();
        List<UUID> daEliminare = appuntamentoRepository
                .idFuturiDelPaziente(pazienteId, adesso.toLocalDate(), adesso.toLocalTime());
        if (!daEliminare.isEmpty()) {
            // Contengono il nome del paziente e dopo non si potrebbero più collegare a lui.
            googleAvvisoRepository.eliminaDegliAppuntamenti(professionistaId, daEliminare);
        }
        googleAllineamento.segnaTutti(professionistaId, daEliminare);
        appuntamentoRepository.eliminaFuturiDelPaziente(pazienteId, adesso.toLocalDate(), adesso.toLocalTime());
    }

    @Transactional
    public void deArchivia(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = dettaglio(professionistaId, pazienteId);
        paziente.setArchiviato(false);
        pazienteRepository.save(paziente);
    }

    /** Chi è archiviato da almeno un anno. Nessuno viene eliminato da solo: decide il professionista. */
    public List<Paziente> archiviatiDaRivedere(UUID professionistaId) {
        return pazienteRepository.archiviatiDaRivedere(professionistaId,
                AgendaTempo.adesso().minusYears(1).atZone(AgendaTempo.FUSO).toInstant());
    }

    /** «Tieni»: resta archiviato e si ripropone dopo un altro anno. */
    @Transactional
    public void conserva(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = archiviato(professionistaId, pazienteId);
        paziente.conserva();
        pazienteRepository.save(paziente);
    }

    /** Si è premuto «Tieni» per sbaglio: torna subito tra quelli da rivedere. */
    @Transactional
    public void annullaConserva(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = archiviato(professionistaId, pazienteId);
        paziente.annullaConserva();
        pazienteRepository.save(paziente);
    }

    private Paziente archiviato(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = dettaglio(professionistaId, pazienteId);
        if (!paziente.isArchiviato()) {
            throw new PazienteNonArchiviatoException("Il paziente non è archiviato.");
        }
        return paziente;
    }

    @Transactional
    public void attiva(String token, String nuovaPassword) {
        TokenAzione tokenAzione = tokenAzioneRepository.findByTokenHash(TokenAzione.hash(token))
                .filter(TokenAzione::isValido)
                .filter(t -> t.getTipo() == TipoToken.INVITO)
                .orElseThrow(TokenNonValidoException::new);

        Paziente paziente = pazienteRepository.findById(tokenAzione.getPazienteId())
                .orElseThrow(PazienteNonTrovatoException::new);

        boolean emailUsataDaProfessionista = professionistaRepository.findByEmail(paziente.getEmail()).isPresent();
        boolean emailUsataDaAltroPazienteAttivo = pazienteRepository
                .existsByEmailAndStatoAccount(paziente.getEmail(), StatoAccountPaziente.ATTIVO);
        if (emailUsataDaProfessionista || emailUsataDaAltroPazienteAttivo) {
            throw new EmailGiaInUsoException();
        }

        paziente.setPasswordHash(passwordEncoder.encode(nuovaPassword));
        paziente.setStatoAccount(StatoAccountPaziente.ATTIVO);
        pazienteRepository.save(paziente);

        tokenAzioneRepository.delete(tokenAzione);
    }
}
