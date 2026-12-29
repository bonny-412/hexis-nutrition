package com.hexisnutrition.backend.pianialimentari;

import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteArchiviatoException;
import com.hexisnutrition.backend.pazienti.PazienteNonTrovatoException;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.pazienti.Plicometria;
import com.hexisnutrition.backend.pazienti.PlicometriaRepository;
import com.hexisnutrition.backend.pazienti.Visita;
import com.hexisnutrition.backend.pazienti.VisitaRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PianoAlimentareService {

    private static final List<TipoPasto> PASTI_TEMPLATE = List.of(
            TipoPasto.COLAZIONE, TipoPasto.SPUNTINO_MATTINA, TipoPasto.PRANZO,
            TipoPasto.SPUNTINO_POMERIGGIO, TipoPasto.CENA);
    private static final Map<TipoPasto, String> NOMI_PASTI_TEMPLATE = Map.of(
            TipoPasto.COLAZIONE, "Colazione",
            TipoPasto.SPUNTINO_MATTINA, "Spuntino mattina",
            TipoPasto.PRANZO, "Pranzo",
            TipoPasto.SPUNTINO_POMERIGGIO, "Spuntino pomeriggio",
            TipoPasto.CENA, "Cena");

    private final PianoAlimentareRepository pianoAlimentareRepository;
    private final PastoRepository pastoRepository;
    private final PianoGiornoMacroTargetRepository pianoGiornoMacroTargetRepository;
    private final PianoEsempioRepository pianoEsempioRepository;
    private final PianoAlimentoRigaRepository pianoAlimentoRigaRepository;
    private final PazienteRepository pazienteRepository;
    private final VisitaRepository visitaRepository;
    private final PlicometriaRepository plicometriaRepository;
    private final CalcolatoreTdee calcolatoreTdee;

    public PianoAlimentareService(PianoAlimentareRepository pianoAlimentareRepository, PastoRepository pastoRepository,
            PianoGiornoMacroTargetRepository pianoGiornoMacroTargetRepository,
            PianoEsempioRepository pianoEsempioRepository, PianoAlimentoRigaRepository pianoAlimentoRigaRepository,
            PazienteRepository pazienteRepository, VisitaRepository visitaRepository,
            PlicometriaRepository plicometriaRepository, CalcolatoreTdee calcolatoreTdee) {
        this.pianoAlimentareRepository = pianoAlimentareRepository;
        this.pastoRepository = pastoRepository;
        this.pianoGiornoMacroTargetRepository = pianoGiornoMacroTargetRepository;
        this.pianoEsempioRepository = pianoEsempioRepository;
        this.pianoAlimentoRigaRepository = pianoAlimentoRigaRepository;
        this.pazienteRepository = pazienteRepository;
        this.visitaRepository = visitaRepository;
        this.plicometriaRepository = plicometriaRepository;
        this.calcolatoreTdee = calcolatoreTdee;
    }

    private Paziente pazienteDiProprieta(UUID professionistaId, UUID pazienteId) {
        Paziente paziente = pazienteRepository.findById(pazienteId).orElseThrow(PazienteNonTrovatoException::new);
        if (!paziente.getProfessionistaId().equals(professionistaId)) {
            throw new PazienteNonTrovatoException();
        }
        return paziente;
    }

    private Optional<Visita> ultimaVisita(UUID pazienteId) {
        return visitaRepository.findAllByPazienteIdOrderByDataVisitaAscCreatoIlAsc(pazienteId).stream()
                .max(Visita.ORDINE_CRONOLOGICO);
    }

    @Transactional
    public PianoAlimentareResponse creaBozza(UUID professionistaId, CreaPianoAlimentareRequest request) {
        Paziente paziente = pazienteDiProprieta(professionistaId, request.pazienteId());
        if (paziente.isArchiviato()) {
            throw new PazienteArchiviatoException();
        }

        Optional<Visita> visitaOpt = ultimaVisita(paziente.getId());
        PianoAlimentare piano = new PianoAlimentare(paziente.getId(), professionistaId,
                visitaOpt.map(Visita::getId).orElse(null), request.nome(), request.modalita());
        if (request.dataInizio() != null) {
            piano.setDataInizio(request.dataInizio());
        }

        if (visitaOpt.isPresent()) {
            Visita visita = visitaOpt.get();
            Plicometria plicometria = plicometriaRepository.findByVisitaId(visita.getId()).orElse(null);
            Optional<SuggerimentoTdee> suggerimento = calcolatoreTdee.perPiano(paziente, visita, plicometria);
            suggerimento.ifPresent(s -> {
                piano.setObiettivoKcalSuggerito(s.calorieSuggerite());
                piano.setBmrCalcolato(s.bmr());
                piano.setTdeeCalcolato(s.tdee());
                piano.setFormulaBmrUsata(s.formulaUsata());
                piano.setSottoSogliaSicurezza(s.sottoSogliaSicurezza());
                piano.setObiettivoKcal(s.calorieSuggerite());
            });
        }
        pianoAlimentareRepository.save(piano);

        switch (request.modalita()) {
            case PASTI -> creaPastiTemplate(piano.getId());
            case MACRO -> creaGiorniMacroTemplate(piano.getId());
            case ESEMPI -> creaEsempiTemplate(piano.getId());
        }

        return dettaglio(professionistaId, piano.getId());
    }

    private void creaPastiTemplate(UUID pianoId) {
        for (GiornoSettimana giorno : GiornoSettimana.values()) {
            int ordine = 0;
            for (TipoPasto tipo : PASTI_TEMPLATE) {
                pastoRepository.save(new Pasto(pianoId, giorno, NOMI_PASTI_TEMPLATE.get(tipo), tipo, null, ordine++));
            }
        }
    }

    private void creaGiorniMacroTemplate(UUID pianoId) {
        for (GiornoSettimana giorno : GiornoSettimana.values()) {
            pianoGiornoMacroTargetRepository.save(
                    new PianoGiornoMacroTarget(pianoId, giorno, null, null, null, null, null));
        }
    }

    private void creaEsempiTemplate(UUID pianoId) {
        int ordine = 0;
        for (TipoPasto tipo : PASTI_TEMPLATE) {
            pianoEsempioRepository.save(new PianoEsempio(pianoId, tipo, NOMI_PASTI_TEMPLATE.get(tipo), ordine++, null));
        }
    }

    private PianoAlimentare pianoDiProprieta(UUID professionistaId, UUID pianoId) {
        PianoAlimentare piano = pianoAlimentareRepository.findById(pianoId)
                .orElseThrow(PianoAlimentareNonTrovatoException::new);
        if (!piano.getProfessionistaId().equals(professionistaId)) {
            throw new PianoAlimentareNonTrovatoException();
        }
        return piano;
    }

    /** Come pianoDiProprieta, ma per modificarlo: con il paziente archiviato il piano si può solo leggere. */
    private PianoAlimentare pianoDaModificare(UUID professionistaId, UUID pianoId) {
        PianoAlimentare piano = pianoDiProprieta(professionistaId, pianoId);
        if (pazienteDiProprieta(professionistaId, piano.getPazienteId()).isArchiviato()) {
            throw new PazienteArchiviatoException();
        }
        return piano;
    }

    public PianoAlimentareResponse dettaglio(UUID professionistaId, UUID pianoId) {
        PianoAlimentare piano = pianoDiProprieta(professionistaId, pianoId);
        Paziente paziente = pazienteRepository.findById(piano.getPazienteId())
                .orElseThrow(PazienteNonTrovatoException::new);

        List<PastoResponse> pasti = List.of();
        List<GiornoMacroTargetResponse> giorniMacroTarget = List.of();
        List<EsempioResponse> esempi = List.of();

        if (piano.getModalita() == ModalitaPiano.PASTI) {
            // Il repository ordina per il valore stringa dell'enum (alfabetico): qui va trattato
            // solo come "prendi tutto" e riordinato in Java secondo l'ordine naturale dell'enum
            // (vedi ruling Task 1: GiornoSettimana/TipoPasto sono @Enumerated(EnumType.STRING)).
            List<Pasto> listaPasti = pastoRepository.findAllByPianoIdOrderByGiornoSettimanaAscOrdineAsc(pianoId);
            listaPasti = listaPasti.stream()
                    .sorted(Comparator.comparing(Pasto::getGiornoSettimana).thenComparing(Pasto::getOrdine))
                    .toList();
            List<UUID> pastoIds = listaPasti.stream().map(Pasto::getId).toList();
            Map<UUID, List<PianoAlimentoRiga>> righePerPasto = pianoAlimentoRigaRepository
                    .findAllByPastoIdInOrderByOrdineAsc(pastoIds).stream()
                    .collect(Collectors.groupingBy(PianoAlimentoRiga::getPastoId));
            pasti = listaPasti.stream()
                    .map(p -> PastoResponse.da(p, righePerPasto.getOrDefault(p.getId(), List.of())))
                    .toList();
        } else if (piano.getModalita() == ModalitaPiano.MACRO) {
            giorniMacroTarget = pianoGiornoMacroTargetRepository.findAllByPianoId(pianoId).stream()
                    .map(GiornoMacroTargetResponse::da).toList();
        } else {
            // Stessa nota: riordino in Java per lo stesso motivo (TipoPasto è @Enumerated(EnumType.STRING)).
            List<PianoEsempio> listaEsempi = pianoEsempioRepository.findAllByPianoIdOrderByTipoPastoAscOrdineAsc(pianoId);
            listaEsempi = listaEsempi.stream()
                    .sorted(Comparator.comparing(PianoEsempio::getTipoPasto).thenComparing(PianoEsempio::getOrdine))
                    .toList();
            List<UUID> esempioIds = listaEsempi.stream().map(PianoEsempio::getId).toList();
            Map<UUID, List<PianoAlimentoRiga>> righePerEsempio = pianoAlimentoRigaRepository
                    .findAllByEsempioIdInOrderByOrdineAsc(esempioIds).stream()
                    .collect(Collectors.groupingBy(PianoAlimentoRiga::getEsempioId));
            esempi = listaEsempi.stream()
                    .map(e -> EsempioResponse.da(e, righePerEsempio.getOrDefault(e.getId(), List.of())))
                    .toList();
        }

        return new PianoAlimentareResponse(piano.getId(), piano.getPazienteId(),
                paziente.getNome() + " " + paziente.getCognome(), paziente.getNome(), paziente.getCognome(),
                paziente.isArchiviato(),
                piano.getNome(), piano.getModalita(),
                piano.statoEffettivo(), piano.getDataInizio(), piano.getDataFine(), piano.getObiettivoKcal(),
                piano.getObiettivoKcalSuggerito(), piano.getBmrCalcolato(), piano.getTdeeCalcolato(),
                piano.getFormulaBmrUsata(), piano.isSottoSogliaSicurezza(), pasti, giorniMacroTarget, esempi,
                piano.getVersione(), piano.getAggiornatoIl());
    }

    @Transactional
    public PianoAlimentareResponse aggiorna(UUID professionistaId, UUID pianoId, AggiornaPianoAlimentareRequest request) {
        PianoAlimentare piano = pianoDaModificare(professionistaId, pianoId);
        if (piano.statoEffettivo() == StatoPianoVisualizzato.CONCLUSO) {
            throw new PianoAlimentareNonModificabileException();
        }
        if (request.versione() != null && request.versione() != piano.getVersione()) {
            throw new PianoModificatoAltroveException();
        }
        if (request.dataFine() != null && request.dataFine().isBefore(piano.getDataInizio())) {
            throw new PianoAlimentareNonValidoException("La data di fine non può precedere la data di inizio");
        }
        // Un piano attivo ha sempre una data di fine (deciso il 28/11/2026): non la si può togliere modificandolo.
        if (piano.getStato() == StatoPiano.ATTIVO && request.dataFine() == null) {
            throw new PianoAlimentareNonValidoException("Un piano attivo deve avere una data di fine");
        }
        if (request.modalita() != null && request.modalita() != piano.getModalita()) {
            // Solo la struttura della modalità attiva è persistita: quella lasciata va svuotata, poi sotto
            // viene popolata la nuova con il contenuto della richiesta.
            svuotaStruttura(pianoId, piano.getModalita());
            piano.setModalita(request.modalita());
        }
        piano.setNome(request.nome());
        piano.setDataFine(request.dataFine());
        piano.setObiettivoKcal(request.obiettivoKcal());
        piano.segnaAggiornato();
        // Flush subito: l'UPDATE con "where versione = ?" fallisce qui se un salvataggio concorrente è
        // arrivato prima, e la risposta riporta la versione già incrementata.
        try {
            pianoAlimentareRepository.saveAndFlush(piano);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new PianoModificatoAltroveException();
        }

        switch (piano.getModalita()) {
            case PASTI -> sostituisciPasti(pianoId, request.pasti() != null ? request.pasti() : List.of());
            case MACRO -> sostituisciGiorniMacro(pianoId,
                    request.giorniMacroTarget() != null ? request.giorniMacroTarget() : List.of());
            case ESEMPI -> sostituisciEsempi(pianoId, request.esempi() != null ? request.esempi() : List.of());
        }

        return dettaglio(professionistaId, pianoId);
    }

    private void sostituisciPasti(UUID pianoId, List<PastoRequest> richieste) {
        List<Pasto> esistenti = pastoRepository.findAllByPianoIdOrderByGiornoSettimanaAscOrdineAsc(pianoId);
        List<UUID> idEsistenti = esistenti.stream().map(Pasto::getId).toList();
        pianoAlimentoRigaRepository.deleteAllByPastoIdIn(idEsistenti);
        pastoRepository.deleteAllByPianoId(pianoId);

        int ordine = 0;
        for (PastoRequest richiesta : richieste) {
            Pasto pasto = pastoRepository.save(new Pasto(pianoId, richiesta.giornoSettimana(), richiesta.nome(),
                    richiesta.tipo(), richiesta.nota(), ordine++));
            salvaRighePerPasto(pasto.getId(), richiesta.righe());
        }
    }

    private void salvaRighePerPasto(UUID pastoId, List<RigaAlimentoRequest> righe) {
        if (righe == null) {
            return;
        }
        int ordineRiga = 0;
        for (RigaAlimentoRequest riga : righe) {
            pianoAlimentoRigaRepository.save(PianoAlimentoRiga.perPasto(pastoId, riga.alimentoId(), riga.nome(),
                    riga.kcal100g(), riga.proteine100g(), riga.carboidrati100g(), riga.grassi100g(),
                    riga.zuccheri100g(), riga.fibre100g(), riga.ferro100mg(), riga.calcio100mg(), riga.acqua100g(),
                    riga.grammi(), ordineRiga++));
        }
    }

    private void sostituisciGiorniMacro(UUID pianoId, List<GiornoMacroTargetRequest> richieste) {
        pianoGiornoMacroTargetRepository.deleteAllByPianoId(pianoId);
        pianoGiornoMacroTargetRepository.flush();
        for (GiornoMacroTargetRequest richiesta : richieste) {
            pianoGiornoMacroTargetRepository.save(new PianoGiornoMacroTarget(pianoId, richiesta.giornoSettimana(),
                    richiesta.kcalTarget(), richiesta.proteineTarget(), richiesta.carboidratiTarget(),
                    richiesta.grassiTarget(), richiesta.nota()));
        }
    }

    @Transactional
    public void attiva(UUID professionistaId, UUID pianoId) {
        PianoAlimentare piano = pianoDaModificare(professionistaId, pianoId);
        if (piano.getStato() != StatoPiano.BOZZA) {
            throw new PianoNonAttivabileException("Si possono attivare solo i piani in bozza.");
        }
        if (piano.getDataInizio().isAfter(LocalDate.now())) {
            throw new PianoNonAttivabileException("Il piano inizia in una data futura: potrai attivarlo da quel giorno.");
        }
        // Deciso il 28/11/2026: si attiva solo un piano con la data di fine (resta facoltativa nelle bozze).
        if (piano.getDataFine() == null) {
            throw new PianoNonAttivabileException("Inserisci la data di fine per attivare il piano.");
        }
        try {
            LocalDate oggi = LocalDate.now();
            pianoAlimentareRepository.findAllByPazienteIdAndStato(piano.getPazienteId(), StatoPiano.ATTIVO)
                    .forEach(precedente -> {
                        precedente.setStato(StatoPiano.TERMINATO);
                        // Il precedente finisce oggi: nello storico i due periodi non si sovrappongono.
                        // Mai prima del suo inizio (vincolo V37), né spostando in avanti una fine già passata.
                        if (precedente.getDataFine() == null || precedente.getDataFine().isAfter(oggi)) {
                            precedente.setDataFine(precedente.getDataInizio().isAfter(oggi) ? precedente.getDataInizio() : oggi);
                        }
                        pianoAlimentareRepository.save(precedente);
                    });
            // Gli UPDATE dei precedenti devono arrivare al DB prima di quello che attiva il nuovo piano:
            // l'indice unico uq_piani_alimentari_un_attivo_per_paziente (V35) non è differibile, e Hibernate
            // altrimenti li ordinerebbe come le entità sono entrate nel contesto (il nuovo piano per primo).
            pianoAlimentareRepository.flush();
            piano.setStato(StatoPiano.ATTIVO);
            pianoAlimentareRepository.saveAndFlush(piano);
        } catch (DataIntegrityViolationException | ObjectOptimisticLockingFailureException e) {
            // Un'attivazione concorrente per lo stesso paziente: o ha già terminato il precedente
            // (versione cambiata) o ha già un piano ATTIVO (indice unico). Questa si annulla.
            throw new PianoGiaAttivoException();
        }
    }

    @Transactional
    public void elimina(UUID professionistaId, UUID pianoId) {
        PianoAlimentare piano = pianoDaModificare(professionistaId, pianoId);
        if (piano.getStato() != StatoPiano.BOZZA) {
            throw new PianoAlimentareNonEliminabileException();
        }
        svuotaStruttura(pianoId, piano.getModalita());
        pianoAlimentareRepository.delete(piano);
    }

    private void svuotaStruttura(UUID pianoId, ModalitaPiano modalita) {
        switch (modalita) {
            case PASTI -> sostituisciPasti(pianoId, List.of());
            case MACRO -> sostituisciGiorniMacro(pianoId, List.of());
            case ESEMPI -> sostituisciEsempi(pianoId, List.of());
        }
    }

    public org.springframework.data.domain.Page<PianoAlimentare> cerca(UUID professionistaId,
            CriteriRicercaPianiAlimentari criteri, org.springframework.data.domain.Pageable pageable) {
        List<org.springframework.data.jpa.domain.Specification<PianoAlimentare>> specifiche = new java.util.ArrayList<>();
        specifiche.add(PianoAlimentareSpecifications.delProfessionista(professionistaId));
        if (criteri.ricerca() != null && !criteri.ricerca().isBlank()) {
            specifiche.add(PianoAlimentareSpecifications.conRicerca(criteri.ricerca()));
        }
        if (criteri.stato() != null) {
            specifiche.add(PianoAlimentareSpecifications.conStato(criteri.stato()));
        }
        if (criteri.pazienteId() != null) {
            specifiche.add(PianoAlimentareSpecifications.delPaziente(criteri.pazienteId()));
        } else {
            // La lista generale non mostra i piani dei pazienti archiviati; la tab piani della scheda di un
            // paziente (che passa pazienteId) li mostra anche se il paziente è archiviato.
            specifiche.add(PianoAlimentareSpecifications.diPazientiNonArchiviati());
        }
        if (criteri.escludiAttivo()) {
            specifiche.add(PianoAlimentareSpecifications.nonAttivo());
        }
        if (criteri.escludiBozze()) {
            specifiche.add(PianoAlimentareSpecifications.nonBozza());
        }
        if (criteri.dataInizioDa() != null || criteri.dataInizioA() != null) {
            specifiche.add(PianoAlimentareSpecifications.conDataInizioTra(criteri.dataInizioDa(), criteri.dataInizioA()));
        }
        if (criteri.dataFineDa() != null || criteri.dataFineA() != null) {
            specifiche.add(PianoAlimentareSpecifications.conDataFineTra(criteri.dataFineDa(), criteri.dataFineA()));
        }
        return pianoAlimentareRepository.findAll(
                org.springframework.data.jpa.domain.Specification.allOf(specifiche), pageable);
    }

    private void sostituisciEsempi(UUID pianoId, List<EsempioRequest> richieste) {
        List<PianoEsempio> esistenti = pianoEsempioRepository.findAllByPianoIdOrderByTipoPastoAscOrdineAsc(pianoId);
        List<UUID> idEsistenti = esistenti.stream().map(PianoEsempio::getId).toList();
        pianoAlimentoRigaRepository.deleteAllByEsempioIdIn(idEsistenti);
        pianoEsempioRepository.deleteAllByPianoId(pianoId);

        int ordine = 0;
        for (EsempioRequest richiesta : richieste) {
            PianoEsempio esempio = pianoEsempioRepository.save(
                    new PianoEsempio(pianoId, richiesta.tipoPasto(), richiesta.nome(), ordine++, richiesta.nota()));
            if (richiesta.righe() != null) {
                int ordineRiga = 0;
                for (RigaAlimentoRequest riga : richiesta.righe()) {
                    pianoAlimentoRigaRepository.save(PianoAlimentoRiga.perEsempio(esempio.getId(), riga.alimentoId(),
                            riga.nome(), riga.kcal100g(), riga.proteine100g(), riga.carboidrati100g(),
                            riga.grassi100g(), riga.zuccheri100g(), riga.fibre100g(), riga.ferro100mg(),
                            riga.calcio100mg(), riga.acqua100g(), riga.grammi(), ordineRiga++));
                }
            }
        }
    }
}
