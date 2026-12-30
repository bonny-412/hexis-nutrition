---
title: 0011 - Gerarchia dei riquadri (protagonista, strumenti, contesto)
tags: [adr, ui, frontend, layout]
stato: in-discussione
creato: 2026-11-26
aggiornato: 2026-12-30
fonti: [../log.md]
---

# ADR 0011 — Gerarchia dei riquadri

## Contesto

Dopo il terzo giro di revisione UI, quasi ogni contenuto stava in una card bianca con lo stesso bordo, lo stesso arrotondamento e lo stesso spazio interno. In Dashboard c'erano 7 riquadri, nella scheda paziente circa 11. Le card erano coerenti, ma pesavano tutte uguale. Un contatore o "Nessuna plicometria registrata" pesavano quanto gli impegni del giorno o il grafico del peso. Era il punto in cui Hexis somigliava di più a un kit SaaS generico.

## Decisione

Tre livelli, applicati per ora a **Dashboard** e **scheda paziente**:

| Livello | Aspetto | Dove |
|---|---|---|
| Protagonista | card con ombra `--elev` (una per pagina o per tab) | Dashboard: "Prossimi impegni". Panoramica: grafico Composizione (il peso sta nella fascia dal 2026-12-22; il grafico BMI, doppione della fascia, tolto il 2026-12-23) |
| Strumento | card piatta (bordo, nessuna ombra) | "Visite da concludere", "Piani", "Archiviati da più di un anno" (dal 2026-12-30, prima una sola card "Da fare" con cinque linguette), "Pazienti da richiamare", Profilo, card Plicometria e Circonferenze con dati |
| Contesto | nessun riquadro, appoggiato allo sfondo, separatori sottili | striscia della settimana (dal 2026-12-22), contatori della Dashboard |

Regola: un blocco con **azioni per riga** (pulsanti, "Completa", "Nuovo appuntamento") è uno strumento e resta in card. Il livello contesto è solo per numeri e informazioni da leggere. "Pazienti da richiamare" era stata provata senza riquadro e scartata da Andrea: una lista di righe con pulsanti, senza contorno, sembrava sciolta nella pagina.

Le sezioni vuote (Plicometria e Circonferenze senza dati) diventano un riquadro tratteggiato, come la riga della BIA, invece di una card piena.

La testata petrolio (Dashboard e paziente) è l'identità della pagina, non un riquadro di contenuto. Dal 2026-12-22 contiene anche il dato più importante: la giornata in Dashboard, indicatori e curva nella scheda paziente.

`--elev` sta in `main.css` in entrambi i temi. In scuro l'ombra è più profonda, perché un'ombra chiara sul petrolio non si vedrebbe.

## Alternative scartate

- **Arrotondamenti diversi per livello**: rimandati. Con ombra e assenza di riquadro la gerarchia si legge già. Cambiare i raggi tocca tutti i componenti shadcn.
- **Rifare tutta l'app in un colpo**: si parte dalle due pagine più viste, poi si estende.

## Stato

`in-discussione`: provato da Andrea stasera mostrando l'app a Edoardo, l'amico che finanzia il progetto. Se regge, si estende ad Agenda, liste Pazienti/Piani, editor della visita e del piano.

## Misure comuni (2026-12-21)

- **Dashboard senza pazienti** (2026-12-28, `components/dashboard/PrimoPazienteCard.vue`): finché non c'è nessun paziente, nemmeno archiviato, il protagonista è il riquadro che invita a creare il primo, l'unico con ombra. «Apri l'agenda» perde il lime e i riquadri senza dati non si mostrano.
- **Linea della giornata** (2026-12-22, `components/dashboard/GiornataTimeline.vue`): nella fascia della Dashboard, dalle 7 alle 20 (si allarga se un impegno sta fuori), con l'ora corrente in lime. Visite da fare chiare, fatte o passate scure, promemoria ambra, indisponibilità sullo sfondo; le annullate non ci sono. Ogni impegno apre il dettaglio in agenda. Nome, iniziali o solo il riquadro secondo la larghezza. Non compare se oggi non c'è nulla con un orario. In «Prossimi impegni» solo la prima «Avvia visita» è piena. **Sotto 640 px** (2026-12-26) la sostituisce `ProssimiInFascia.vue`: i prossimi tre impegni con ora e nome.
- **Percorso del paziente** (2026-12-22, `components/pazienti/PercorsoPaziente.vue` e `PercorsoCurva.vue`): indicatori nella fascia e, solo in Panoramica, la curva delle ultime 5 visite con i piani alimentari sullo stesso asse del tempo. **Sotto 640 px** (2026-12-26, prop `unoAllaVolta`) esce dalla fascia e diventa un riquadro bianco in Panoramica: un indicatore in grande con la sua curva, gli altri in righe da toccare.
  - *Indicatori*: tutti con la cornice. Quelli che cambiano la curva hanno contorno più chiaro, icona del grafico e cursore a mano; quello scelto è pieno. Con una sola misurazione, o visite tutte dello stesso giorno, l'indicatore non è cliccabile (cornice tenue, cursore a freccia; richieste di Andrea). Le variazioni verdi e rosse stanno in una targhetta, perché sul petrolio non si leggono.
  - *Asse*: distanze vere. Arriva alla cosa più lontana tra oggi, prossima visita e fine dei piani, ma il futuro non supera la durata delle visite mostrate (minimo 60 giorni): se oggi è oltre, la linea non c'è.
  - *Piani*: bozze escluse, attivo pieno, conclusi a contorno; ognuno finisce al più tardi quando inizia il successivo e apre il piano. Se non si caricano, la curva resta senza.
- **Ricerca e filtri** (Andrea, 2026-12-22): in Pazienti, Piani e Alimenti stanno direttamente sulla pagina, senza card; il campo ha il fondo `--surf`. Solo il pannello dei filtri aperto ha un riquadro, perché tiene insieme molti campi. «Tabella/Schede» resta su una riga a parte.
- **Colonna del tempo in Pazienti**: provata e tolta il 2026-12-22 (Andrea). Ripeteva le due date già scritte accanto, e per farla entrare i nomi andavano a capo e le iniziali sparivano a 1024 px. Chi non ha una prossima visita si vede già dal trattino e da «Pazienti da richiamare».
- **Form della visita** (2026-12-22, `DatiVisitaForm.vue`): obiettivo, data, altezza, peso e BMI su una riga, tutti alti uguali; due righe quando la scheda è stretta. Le colonne seguono la larghezza della scheda (`@container`), non della finestra, perché accanto può esserci il riepilogo. BIA, plicometria e circonferenze sono righe con un separatore, non riquadri dentro la card.
- **Dentro una visita dello Storico** (2026-12-26, `MisureVisita.vue`): un solo riquadro. Composizione, pliche, tronco e arti sono colonne separate da linee (quattro da 928 px di spazio utile, poi due, poi una); quelle senza dati non compaiono. Le card `PlicometriaCard` e `CirconferenzeCard` restano in Panoramica e accanto al form della visita; le righe si calcolano per tutti in `utils/misureVisita.ts`.
- **Gruppi di campi** (2026-12-26, `components/form/GruppoCampi.vue`): titolo a sinistra dei campi se c'è spazio, altrimenti sopra; linea tra i gruppi. Nelle finestre `compatto`.
- **Altezza dei controlli**: 32 px per pulsanti, campi, filtri a pillola e selettori a segmenti, così in una barra sono tutti allineati.
- **Al tocco 40 px** (Andrea, 2026-12-22): dove il puntatore principale è il dito (`pointer: coarse`) pulsanti, campi, voci dei menu e giorni del calendario salgono a 40 px; con il mouse non cambia nulla. Le misure sono le variabili `--comando*` in `main.css`: per un controllo nuovo usare quelle, non `h-8` o `h-7`. Eccezione: i pulsanti dentro gli impegni dell'agenda, perché mezz'ora è alta 32 px (le stesse azioni sono nel dettaglio).
- **Spazio interno delle card**: 14 px (`p-3.5`) per i pannelli di strumenti, 20 px (`p-5`) per i contenuti.
- **Selezione** in tab e selettori: menta con testo petrolio (`--mint`, `--green-d`); il verde pieno è solo dell'azione principale.
- **Link «Torna a…»**: allineato al bordo del titolo, con 8 px di stacco.
- **Impostazioni a gruppi** (2026-12-28, bozzetto D scelto da Andrea; sostituisce la versione a righe senza card dello stesso giorno): tre gruppi (Accesso, Collegamenti, Aspetto), con il titolo a sinistra come indice e una sola card a destra (`components/impostazioni/GruppoImpostazioni.vue`). Dentro la card le voci sono righe divise da una linea (`RigaImpostazione.vue`), con il comando a destra. Sotto i 1024 px il titolo va sopra la card.
