# Agenda: ridisegno delle tre viste ed eventi su Google Calendar

- **Data**: 2026-12-21
- **Stato**: approvato da Andrea il 2026-12-21. Piani: [agenda](../plans/2026-12-21-agenda-ridisegno.md) e [eventi Google](../plans/2026-12-21-eventi-google-coerenti.md).
- **Scelto da Andrea**: la versione 2, «Agenda da studio», senza colonna laterale; bozzetti di Settimana, Giorno e Mese visti in chat.
- **Parte da**: [2026-11-10-agenda-design.md](2026-11-10-agenda-design.md), [2026-11-27-blocco-su-piu-giorni-design.md](2026-11-27-blocco-su-piu-giorni-design.md), [wiki/moduli/google-calendar.md](../../../wiki/moduli/google-calendar.md)

## 1. Perché

L'agenda funziona, ma sembra un modulo generico e fa faticare in tre punti:

- **Si legge male.** I nomi sono troncati nelle colonne della settimana, una chiusura di più giorni si ripete in ogni colonna con le righe diagonali, le festività accendono intere caselle di giallo.
- **I colori non bastano.** La videochiamata si distingue solo per un bordo scuro; per capire gli altri serve la legenda in fondo alla pagina.
- **Non risponde alla domanda più frequente**: «dove ho posto?». In Giorno gli impegni sono un elenco, quindi un'ora libera non si vede. In Settimana cliccare un orario vuoto non fa nulla.

**Riuscita**: aprendo l'agenda si capisce in un colpo d'occhio chi arriva adesso, che tipo di impegno è e dov'è il prossimo buco; e da quel buco si crea l'appuntamento con giorno e ora già scritti.

## 2. Obiettivi, non obiettivi, da evitare

**Obiettivi**: tre viste con le stesse regole di colore e di testo; tipo riconoscibile senza legenda; spazi liberi visibili e cliccabili; stesse regole su telefono e in tema scuro; eventi su Google Calendar coerenti con Hexis.

**Non obiettivi**: trascinare o ridimensionare gli impegni (tocca sovrapposizioni e invio a Google: merita un design suo); orari di apertura dello studio configurabili; vista stampabile; ricerca nell'agenda; modifiche agli endpoint dell'agenda.

**Da evitare**, anche se tecnicamente funzionasse: un'agenda che per essere bella mostra meno impegni di oggi; il tipo affidato al solo colore; animazioni quando si cambia periodo; un secondo stile di pulsanti o selettori diverso dal resto di Hexis.

## 3. Approcci considerati

| | Cosa cambia | Pro | Contro |
|---|---|---|---|
| 1. Rifinitura | Solo colori e spazi | Poco lavoro | Gli orari liberi restano invisibili |
| **2. Agenda da studio (scelta)** | Barra unica, linea oraria in Giorno, chiusure in fascia, nuovi colori | Risolve tutti i punti del §1, dà tutta la larghezza ai giorni | Va riscritto il disegno delle tre viste |
| 3. Con colonna laterale | Come la 2, più mini-calendario e prossimi impegni a sinistra | Salto rapido tra i mesi | Toglie circa 240 px ai giorni e ripete la Dashboard |

## 4. Regole comuni alle tre viste

### 4.1 Un solo riquadro

Barra e calendario stanno nello stesso riquadro (raggio 16 px). Il titolo della pagina è il periodo; `<h1>Agenda</h1>` resta solo per gli screen reader. Il sottotitolo e la legenda si eliminano.

```
┌──────────────────────────────────────────────────────────────────────┐
│ 21 – 27 dicembre 2026   ‹ Oggi ›       Settimana ▾  Filtra  [+ Nuovo] │
├──────────────────────────────────────────────────────────────────────┤
│        lun 21    mar 22    mer 23    gio 24   ven 25   sab 26  dom 27 │
│                                      ▐ Chiusura natalizia ──────────▌ │
│ 09:00  ┌───────┐                                                      │
│        │L.Ferri│                                                      │
└──────────────────────────────────────────────────────────────────────┘
```

- Periodo in Fraunces corsivo, come gli altri titoli. Pulsanti da 32 px, componenti shadcn già in uso.
- **Vista**: menu a tendina con Giorno, Settimana, Mese. La scelta segue le regole attuali (`?vista=` compreso).
- **Filtra**: menu con quattro caselle: Visite in studio, Videoconsulti, Promemoria, Indisponibilità, ognuna con il proprio campione di colore. È qui che si impara il significato dei colori. Quando qualcosa è nascosto il pulsante lo dice («Filtra · 1 nascosto») e il menu offre «Mostra tutto». Il filtro vale finché si resta nella pagina, come oggi.
- **Nuovo**: menu attuale (Nuovo appuntamento, Nuovo promemoria, Nuova indisponibilità).
- Sotto 640 px: prima riga periodo e «Nuovo» (solo icona, con etichetta accessibile), seconda riga frecce, Oggi, vista e filtro.
- Gli avvisi di Google Calendar restano sopra il riquadro.

### 4.2 Colori

| Tipo | Chiaro: fondo / testo | Scuro: fondo / testo | Segno oltre al colore |
|---|---|---|---|
| Visita in studio | `#CFEAE5` / `#06524B` (7,15) | `#17443E` / `#A5E8DD` (7,86) | nessuno: è il caso normale |
| Videoconsulto | `#DDE7F8` / `#234A8C` (6,94) | `#22355A` / `#BCD0F7` (7,83) | icona `Video` |
| Promemoria | `#FFF4D9` / `#6E4700` (7,49) | `#3A3014` / `#EFD283` (8,81) | icona `StickyNote` |
| Indisponibilità | `#E8F0ED` / `#183C3A` (10,38) | `#2A3B37` / `#E4EDEB` (9,9) | icona `Lock` |
| Passato o concluso | `#EEF3F1` / `#506B68` (5,14) | `#1E2E2B` / `#A7B9B5` (6,92) | — |

Tra parentesi il contrasto: tutti sopra 4,5. I valori diventano token in `main.css` (`--ev-studio`, `--ev-studio-fg`, e così via); nei componenti nessun esadecimale.

- Pieno e senza barra laterale colorata, raggio 6 px (8 in Giorno).
- **Concluso**: grigio con la spunta. **Passato ma non concluso**: grigio, senza spunta, con «da concludere» dove c'è spazio (Giorno e dettaglio). **Annullato**: solo contorno, testo barrato; non occupa spazio libero.
- **Festività**: solo il nome in ambra accanto al numero del giorno. **Weekend e chiusure**: fondo appena più scuro (`--agenda-domenica`). Le righe diagonali (`tratteggio-blocco`) si eliminano, anche dalla striscia della Dashboard.
- Oggi: numero in un cerchio verde pieno. I numeri dei giorni passati usano `--fg3`: il grigio più chiaro provato nei bozzetti non arriva a 4,5.

### 4.3 Testi

Minimo 11 px in Mese, 12 in Settimana, 14 in Giorno. Un nome che non entra si tronca con i puntini e resta intero nel `title` e nell'etichetta accessibile, che dice sempre tipo, nome, orario e stato.

### 4.4 Cosa succede al clic

- **Su un impegno**: si apre il dettaglio, già sistemato in questa sessione. In Settimana il menu «…» sugli impegni si toglie, perché copriva il nome; in Giorno resta.
- **Su un orario vuoto** (Settimana e Giorno): si apre «Nuovo appuntamento» con giorno e ora, arrotondata alla mezz'ora precedente. Al passaggio del mouse compare l'ora che verrebbe scelta.
- **Da tastiera**: gli impegni sono raggiungibili con Tab. Le celle vuote no, perché sarebbero oltre 180 fermate: si usa «Nuovo». Le fasce «Libero» in Giorno sono pulsanti veri.
- `AppuntamentoDialog` riceve una nuova prop facoltativa `oraIniziale: string | null` (`HH:mm`), usata da `inizializza()` solo in creazione. Durata e controlli restano quelli attuali.

### 4.5 Ora corrente

Un composable `useAdesso` condiviso aggiorna l'ora ogni minuto e quando la scheda torna visibile. Alimenta la linea dell'ora, il passaggio al grigio, gli spazi liberi, «Avvia visita» e il riepilogo della Dashboard, che oggi si aggiorna solo ricaricando.

## 5. Settimana

- Griglia 07:00–20:00 con `PX_PER_ORA` da 58 a 64.
- Il calendario scorre dentro il proprio riquadro: intestazione dei giorni e colonna delle ore restano ferme. Altezza: quella che resta nella finestra, minimo 480 px.
- All'apertura mostra un'ora prima di adesso se la settimana contiene oggi, altrimenti le 08:00. Non riscorre dopo un salvataggio o un filtro.
- Impegno su due righe: nome, poi orario. Sotto i 30 minuti una riga sola con ora e nome.
- **Fascia in alto** per ciò che non ha un orario: chiusure a giornate intere, disegnate una volta sola da un giorno all'altro, e promemoria senza orario. Le chiusure che proseguono oltre la settimana hanno il bordo aperto da quel lato. Al massimo tre righe, poi «altri N» che apre il giorno.
- Le indisponibilità a orari stanno nella griglia.
- Sovrapposizioni: la cascata attuale (`impaginaSovrapposizioni`, `stileCorsia`), con un bordo del colore dello sfondo per staccare gli impegni.
- Linea dell'ora sul giorno di oggi, con l'orario nella colonna delle ore.
- Telefono: le sette colonne scorrono in orizzontale (minimo 120 px l'una) con la colonna delle ore ferma, partendo da oggi.

## 6. Giorno

```
 08:00
 09:00  ┌ Lucia Ferri ─────────────────── ✓ ┐
        │ 09:00–10:00 · Controllo mensile   │        Da fare oggi
 10:00  └───────────────────────────────────┘        ☐ Richiamare il laboratorio
 11:00  ┌ Paolo Conti ────── [▷ Avvia visita] ┐
        └─────────────────────────────────────┘
 12:00  ╌╌ Libero 12:00–15:00 ╌╌ + ╌╌╌╌╌╌╌╌╌╌╌
```

- Linea oraria a durata reale, stessa scala della Settimana.
- **Libero**: fascia tratteggiata dove c'è almeno un'ora tra due impegni. Solo da adesso in poi, mai nei giorni passati, mai con un filtro attivo (direbbe libero un orario occupato). Promemoria e annullati non occupano; visite e indisponibilità sì. Prima del primo impegno e dopo l'ultimo non si scrive nulla: Hexis non conosce gli orari dello studio. Il clic apre «Nuovo appuntamento» all'inizio della fascia, arrotondato in avanti alla mezz'ora, solo se resta dentro la fascia.
- **Avvia visita** solo sul prossimo appuntamento di oggi, o su quello in corso; per gli altri è nel menu e nel dettaglio.
- Impegni sovrapposti affiancati a larghezza uguale; da quattro in su si usa la cascata.
- «Da fare oggi» a destra da 1024 px; sotto, sopra la linea oraria. Se vuoto non compare.
- Chiusura a giornata intera: fascia in cima, e la linea oraria resta usabile.
- Giornata senza impegni: linea oraria vuota con «Nessun impegno» e il pulsante «Nuovo appuntamento». Con filtro attivo il testo dice che ci sono impegni nascosti.

## 7. Mese

- Fino a tre impegni per giorno. Se sono di più, due e «altri N», che apre il Giorno. Ogni riga: ora e nome, con fondo del tipo.
- Le chiusure sono fasce continue sulla settimana, sopra gli impegni. Contano come una riga.
- Il conteggio «5 visite» si toglie: lo dicono già le righe. Resta nell'etichetta accessibile del giorno.
- Clic sul numero o sullo spazio vuoto: apre il Giorno. Giorni di altri mesi con numero più tenue ma leggibile.
- Telefono: numero e fino a tre puntini colorati, chiusura come fondo; il tocco apre il Giorno.

## 8. Dashboard

La striscia della settimana usa gli stessi colori: niente diagonali né caselle gialle, nome della festività in ambra, lucchetto per le indisponibilità, puntino blu per i videoconsulti.

## 9. Eventi su Google Calendar

Controllati nel codice (`ConversioneEventi`, `GoogleCalendarClientImpl`), **non dal vivo**: per quello serve il tuo accesso a Google. Orari, chiusure di più giorni e avvisi sono corretti. Da sistemare:

| Oggi | Problema | Proposta |
|---|---|---|
| Titolo «Bloccato» | In Hexis ora si dice «Indisponibilità» | «Indisponibilità», e con i dettagli completi «Indisponibilità – Chiusura natalizia» |
| La descrizione ripete il testo che è già nel titolo (promemoria e indisponibilità, dettagli completi) | Si legge due volte la stessa cosa | Il testo sta solo nel titolo |
| La descrizione comincia con un indirizzo senza spiegazione | Non si capisce cosa apra | «Apri in Hexis: https://…» |
| Link del videoconsulto in fondo alla descrizione | Dal telefono bisogna aprire l'evento e cercarlo | Nel campo «luogo» di Google, che è cliccabile. Solo con i dettagli completi, come oggi |
| Un promemoria segna «occupato», per tutto il giorno se è senza orario | Chi guarda la disponibilità ti vede impegnato quando sei libero | Promemoria come «disponibile» (`transparency: transparent`); il resto resta «occupato» |
| Videoconsulto color Pavone, quasi verde | Si confonde con le visite, e nella nuova agenda è blu | Mirtillo (`colorId` 9). Gli altri colori restano |
| L'interruttore in Impostazioni dice «Mostra nome del paziente e note» | Le note delle visite non vanno su Google, ed è giusto: possono contenere dati di salute | «Mostra nome del paziente, testo dei promemoria e link del videoconsulto» |

Con i dettagli ridotti non cambia nulla sulla privacy: solo il tipo e il link a Hexis.

**Eventi già su Google.** Una modifica in Hexis porta da sola il nuovo formato. Per non avere due stili mescolati, la pulizia già esistente (`GooglePuliziaDettagli`) aggiorna anche gli altri, solo da oggi in avanti:

- migrazione `V44` con `google_eventi.formato_inviato smallint not null default 1`; il formato nuovo è il 2;
- la pulizia prende le righe con dettagli **oppure** formato diversi e manda con lo stesso `events.patch` e `If-Match` anche colore, luogo e disponibilità; svuota esplicitamente il luogo quando i dettagli sono ridotti;
- le righe **non** si segnano da allineare: `events.update` potrebbe far ricomparire eventi cancellati a mano su Google (punto 7 della spec del 2026-12-12). Restano valide tutte le altre protezioni di quella spec.

Questa parte tocca solo il backend e una riga di Impostazioni: può essere fatta e rilasciata separatamente dalle viste.

## 10. Cosa tocca

- Frontend: `views/agenda/AgendaView.vue`, `components/agenda/*` (`AgendaLegenda.vue` si elimina), `utils/agenda.ts`, `utils/agendaStile.ts`, `assets/main.css`, `components/dashboard/SettimanaStrip.vue`, `views/DashboardView.vue`, `components/impostazioni/GoogleCalendarSezione.vue`. Nuovi: `composables/useAdesso.ts`, `utils/spaziLiberi.ts`.
- `FiltroAgenda` diventa l'insieme dei tipi visibili.
- Backend: solo il §9. API dell'agenda invariate.
- Restano i link esistenti: `?data=`, `?vista=`, `?evento=`, `?nuovo=visita|promemoria|blocco`.

## 11. Test

- `spaziLiberi`: buchi sotto e sopra l'ora, impegni sovrapposti, annullati e promemoria ignorati, partenza da adesso, giorno passato, arrotondamento.
- Fasce di più giorni: inizio e fine fuori settimana, più chiusure insieme, «altri N».
- Filtro: tipi nascosti, testo del pulsante, «Libero» assente con filtro attivo.
- Clic su orario vuoto: data e ora corrette nel dialog. Mese: 3, 4 e 0 impegni.
- «Avvia visita» solo sul prossimo; passaggio al grigio con l'orologio finto.
- Google: titolo, descrizione, luogo, disponibilità e colore per tipo e livello di dettaglio; pulizia per formato con 412, 404 ed eventi passati; con dettagli ridotti nessun nome e nessun link video.
- A occhio nel browser: chiaro, scuro, telefono, settimana con chiusura natalizia, nomi lunghi. Dal vivo su Google con l'account di prova.

## 12. Scelte mie, approvate con il design

1. Il titolo «Agenda» sparisce alla vista: lo dicono già il menu e il periodo.
2. Filtro a quattro caselle al posto di Tutti / Visite / Promemoria.
3. «Libero» solo tra due impegni e solo da un'ora in su.
4. Calendario con scorrimento proprio, perché giorni e ore restino visibili.
5. Niente menu «…» sugli impegni della Settimana.
6. Una visita passata non conclusa si dice «da concludere».
7. Promemoria su Google come «disponibile».
8. Aggiornamento automatico degli eventi già su Google, solo da oggi in avanti.

## 13. Lasciato a chi costruisce

Divisione in componenti, nomi dei token, spazi interni, soglia esatta tra una e due righe di testo, resa dell'anteprima dell'ora al passaggio del mouse.
