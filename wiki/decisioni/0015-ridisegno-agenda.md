---
title: 0015 - Ridisegno dell'agenda («Agenda da studio»)
tags: [adr, ui, frontend, agenda]
stato: stabile
creato: 2026-12-22
aggiornato: 2026-12-28
fonti: [../../docs/superpowers/specs/2026-12-21-agenda-ridisegno-design.md, ../../docs/superpowers/plans/2026-12-21-agenda-ridisegno.md, ../log.md]
---

# ADR 0015 — Ridisegno dell'agenda («Agenda da studio»)

## Contesto

Andrea ha chiesto un'agenda più moderna. Quella precedente aveva legenda, filtri a pillola, barre laterali colorate e righe diagonali sulle chiusure. Design approvato il 2026-12-21.

## Decisione

- **Un solo riquadro**: il titolo è il periodo, poi frecce, «Oggi», menu della vista, «Filtra» e «Nuovo». La legenda non c'è più: i colori si imparano dal menu «Filtra».
- **Colori pieni per tipo** (token `--ev-*` in `main.css`): visita verde, videoconsulto blu, promemoria ambra, indisponibilità grigia; icona su tutti tranne la visita in studio. Annullato solo contorno e testo barrato.
- **Passato e da concludere** (dal 2026-12-23, prima era tutto grigio): passato o concluso tiene una tinta chiara del suo tipo (token `--ev-*-passato`); l'indisponibilità resta grigia. Una visita finita ma non registrata ha in più bordo e icona ambra, spiegati in fondo al menu «Filtra». Nel Mese sul telefono è un cerchietto ambra vuoto, nella linea della Dashboard un contorno chiaro.
- **Settimana**: fascia in alto per chiusure a giornate intere e promemoria senza orario, linea dell'ora, un clic su un orario vuoto crea un appuntamento.
- **Giorno**: «Libero» dove c'è almeno un'ora tra due impegni, «Da fare oggi», «Avvia visita» solo sul prossimo appuntamento.
- **Mese**: fino a tre righe per giorno, chiusure come fasce continue; sul telefono puntini.
- **Dashboard**: stessa lingua nella striscia della settimana.

## Scelte prese durante l'implementazione

Il design non le copriva; si possono cambiare.

- Nella striscia della Dashboard il lucchetto c'è solo per i giorni chiusi del tutto.
- La Dashboard segue il cambio di giorno: a mezzanotte si ricarica.
- Una chiusura di più giorni diventa passata solo alla fine; un promemoria con orario appena passa l'ora.
- Un annullato sopra un orario libero si fa da parte a destra, così «Libero» resta leggibile e cliccabile: 48 px con la sola icona, 180 px con nome e orario se la colonna è larga almeno 720 px.
- «Avvia visita» si calcola su tutti gli appuntamenti: se il prossimo è nascosto dal filtro, non compare su un altro.
- Il menu «…» sparisce negli impegni stretti o da 15 minuti; le azioni restano nel dettaglio.
- Nel Mese sul telefono la festività è il numero del giorno in ambra.
- Sotto 640 px «Filtra» è solo icona, con il numero dei tipi nascosti, così la barra resta su due righe. Sopra, se il periodo è lungo, i controlli vanno a capo tutti insieme.
- L'etichetta dell'ora corrente nasconde quella dell'ora intera su cui cade (`oraCoperta`).

## Settimana: blocco «3 visite» (28 dicembre 2026)

Scelto da Andrea su bozzetto: blocco B (numero e nomi) e popup «uno alla volta».

- Se con lo sfalsamento un impegno coprirebbe il nome di un altro, tutto il gruppo sovrapposto diventa un riquadro solo (`BloccoImpegni.vue`, regola in `gruppiConNomiCoperti`). Altrimenti resta lo sfalsamento.
- Il nome di un annullato può restare coperto. Le indisponibilità restano fuori dal blocco: durano ore e nasconderebbero mezza giornata.
- Testo secondo lo spazio: numero e nomi; solo i nomi; primi nomi e «altre N»; «2 visite alle 16:00». Ambra se c'è una visita da concludere.
- Il clic apre il popup di sempre con in più «‹ › 1 di 3», anche con le frecce della tastiera. Parte dal primo impegno non finito; le azioni valgono per quello mostrato. I nomi non sono cliccabili uno per uno.
- **Il popup di un impegno singolo non cambia** (richiesta di Andrea).

## Conseguenze

- Eliminati `AgendaLegenda.vue`, `classiEvento`, `tratteggio-blocco` e il tipo `FiltroAgenda`.
- Un tipo di impegno nuovo richiede i token `--ev-*` nei due temi e una voce in `utils/agendaStile.ts` e `utils/filtroAgenda.ts`.
- `?vista=` accetta solo `giorno`, come prima.

## Limiti noti

- In Mese può comparire «altri 1» anche con una riga libera.
- In Giorno, con Tab si passa prima da «Libero» e poi dagli impegni; annullati e promemoria spostati di lato vengono dopo gli altri, non in ordine di orario.
