package com.hexisnutrition.backend.esportazione;

import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.agenda.AppuntamentoResponse;
import com.hexisnutrition.backend.esportazione.DatiEsportati.Anagrafica;
import com.hexisnutrition.backend.esportazione.DatiEsportati.CalcoliPlicometria;
import com.hexisnutrition.backend.esportazione.DatiEsportati.PianoEsportato;
import com.hexisnutrition.backend.esportazione.DatiEsportati.VisitaEsportata;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteService;
import com.hexisnutrition.backend.pazienti.PlicometriaRepository;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentare;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentareRepository;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentareService;
import com.hexisnutrition.backend.pianialimentari.PianoNotaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Raccoglie tutti i dati di un paziente, riusando le risposte delle API. */
@Service
public class RaccoltaDatiPaziente {

    private final PazienteService pazienteService;
    private final PlicometriaRepository plicometriaRepository;
    private final PianoAlimentareRepository pianoRepository;
    private final PianoAlimentareService pianoService;
    private final PianoNotaService notaService;
    private final AppuntamentoRepository appuntamentoRepository;

    public RaccoltaDatiPaziente(PazienteService pazienteService, PlicometriaRepository plicometriaRepository,
                                PianoAlimentareRepository pianoRepository, PianoAlimentareService pianoService,
                                PianoNotaService notaService, AppuntamentoRepository appuntamentoRepository) {
        this.pazienteService = pazienteService;
        this.plicometriaRepository = plicometriaRepository;
        this.pianoRepository = pianoRepository;
        this.pianoService = pianoService;
        this.notaService = notaService;
        this.appuntamentoRepository = appuntamentoRepository;
    }

    /** REPEATABLE_READ: le parti si leggono con query diverse, ma vengono tutte dallo stesso istante. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DatiEsportati raccogli(UUID professionistaId, UUID pazienteId) {
        Paziente p = pazienteService.dettaglio(professionistaId, pazienteId);
        return new DatiEsportati(DatiEsportati.VERSIONE_FORMATO, Instant.now(), anagrafica(p),
                visite(professionistaId, pazienteId), piani(professionistaId, pazienteId), appuntamenti(p));
    }

    private static Anagrafica anagrafica(Paziente p) {
        return new Anagrafica(p.getId(), p.getNome(), p.getCognome(), p.getCodiceFiscale(), p.getEmail(),
                p.getTelefono(), p.getCellulare(), p.getDataNascita(), p.getSesso(), p.getLavoro(),
                p.getMedicoRiferimento(), p.getStileDiVita(), p.getNote(), p.getTrattamenti(), p.getStatoAccount(),
                p.isArchiviato(), p.getCreatoIl());
    }

    private List<VisitaEsportata> visite(UUID professionistaId, UUID pazienteId) {
        return pazienteService.visite(professionistaId, pazienteId).stream()
                .map(v -> new VisitaEsportata(v, plicometriaRepository.findByVisitaId(v.id())
                        .map(c -> new CalcoliPlicometria(c.getEtaAnni(), c.getSommaPlicheMm(), c.getDensitaCorporea(),
                                c.isLimiteSicurezzaApplicato()))
                        .orElse(null)))
                .toList();
    }

    private List<PianoEsportato> piani(UUID professionistaId, UUID pazienteId) {
        return pianoRepository.findAllByPazienteIdIn(List.of(pazienteId)).stream()
                .sorted(Comparator.comparing(PianoAlimentare::getDataInizio).thenComparing(PianoAlimentare::getCreatoIl))
                .map(piano -> new PianoEsportato(pianoService.dettaglio(professionistaId, piano.getId()),
                        notaService.elenco(professionistaId, piano.getId())))
                .toList();
    }

    private List<AppuntamentoResponse> appuntamenti(Paziente p) {
        return appuntamentoRepository.findAllById(appuntamentoRepository.idDelPaziente(p.getId())).stream()
                .sorted(Comparator.comparing(Appuntamento::getData)
                        .thenComparing(a -> a.getOraInizio() == null ? LocalTime.MIN : a.getOraInizio()))
                .map(a -> AppuntamentoResponse.da(a, p))
                .toList();
    }
}
