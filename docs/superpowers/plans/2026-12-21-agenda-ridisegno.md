# Ridisegno dell'agenda — piano di implementazione

> **Per chi esegue:** SKILL RICHIESTA: superpowers:subagent-driven-development oppure superpowers:executing-plans, un task alla volta. I passi usano caselle `- [ ]`. Per i Task 1 e 5-8 caricare anche `frontend-design:frontend-design`.

**Obiettivo:** le tre viste dell'agenda secondo la versione «Agenda da studio».

**Architettura:** la logica nuova sta in funzioni pure in `utils/` e in un composable; le viste disegnano soltanto. `AgendaView` resta l'unica a caricare dati e ad aprire dialog. API e backend non cambiano.

**Stack:** Vue 3, TypeScript, Tailwind v4, shadcn-vue (reka-ui), `@lucide/vue`, vitest.

**Spec:** [2026-12-21-agenda-ridisegno-design.md](../specs/2026-12-21-agenda-ridisegno-design.md), §§4-8 e 11. Gli eventi Google (§9) hanno un [piano a parte](2026-12-21-eventi-google-coerenti.md).

## Vincoli globali

- **Nessun `git commit`**: li fa solo Andrea. A fine task `git add` dei soli file del task.
- Percorsi relativi a `frontend-professionisti/src/`. Test: `npx vitest run <file>`; tipi: `npx vue-tsc --noEmit`.
- Pulsanti sempre `Button` di shadcn; `<button>` nativo solo per impegni, celle e fasce cliccabili. Nessun esadecimale nei componenti.
- Date con componenti locali, mai `new Date('YYYY-MM-DD')`. Griglia 07:00–20:00, `PX_PER_ORA` = **64**.
- Testo minimo: Mese 11 px, Settimana 12 px, Giorno 14 px. Controlli della barra 32 px. Raggio impegni 6 px (8 in Giorno), riquadro 16 px.
- Il termine è «Indisponibilità». Le query `?data=`, `?vista=`, `?evento=`, `?nuovo=` funzionano come oggi.
- I `data-test` esistenti `agenda-evento-<id>`, `settimana-colonna-<iso>`, `mese-cella-<iso>`, `mese-giorno-<iso>`, `agenda-aggiungi`, `aggiungi-*` restano.

## Attenzioni per la revisione

1. Pagina lasciata aperta oltre mezzanotte: «oggi», linea dell'ora e spazi liberi passano al giorno nuovo (Task 2).
2. Impegno che scavalca le 20:00 o comincia prima delle 07:00: resta visibile e cliccabile dentro la griglia (Task 6 e 7).
3. Clic sull'ultima mezz'ora (19:30): il dialog si apre con 19:30 e la durata la controlla la validazione attuale (Task 4 e 6).
4. Notifica (`?evento=`) su un impegno di un tipo nascosto dal filtro: il dettaglio si apre comunque (Task 5).
5. Due chiusure sovrapposte, o una che attraversa due settimane: nessuna sparisce (Task 3).

---

### Task 1: colori, icone e striscia della Dashboard

**File:** modifica `assets/main.css`, `utils/agendaStile.ts`, `components/dashboard/SettimanaStrip.vue`; crea `utils/agendaStile.spec.ts`, `components/dashboard/SettimanaStrip.spec.ts`.

**Produce** in `agendaStile.ts`:
- `type Momento = { oggi: string; minuti: number }`
- `type AspettoEvento = 'studio' | 'video' | 'promemoria' | 'chiusura' | 'passato' | 'annullato'`
- `aspettoEvento(a: Appuntamento, adesso: Momento): AspettoEvento`
- `classiAspetto(aspetto: AspettoEvento): string`, che sostituisce `classiEvento` (da togliere al Task 8, quando non la usa più nessuno)
- `daConcludere(a: Appuntamento, adesso: Momento): boolean`: visita `PROGRAMMATA` già finita
- `iconaTipo(a: Appuntamento): Component | null`: `Video`, `StickyNote`, `Lock`; `null` per la visita in studio
- `etichettaEvento(a: Appuntamento, adesso: Momento): string`: tipo, nome, orario, stato, per `title` e `aria-label`

- [ ] **Passo 1:** token in `:root` e `.dark`, con i valori della tabella §4.2: `--ev-studio`, `--ev-video`, `--ev-promemoria`, `--ev-chiusura`, `--ev-passato` e gli stessi con `-fg`.
- [ ] **Passo 2: test** di `aspettoEvento` alle 11:00 del 2026-12-21: visita 09:00×60 → `passato`; 10:30×60 → `studio`; `CONCLUSA` di domani → `passato`; `ANNULLATA` → `annullato`; promemoria fatto → `passato`; promemoria senza orario di oggi non fatto → `promemoria`; indisponibilità finita alle 10:00 → `passato`, fino a domani → `chiusura`. `daConcludere` vero solo per la prima. `etichettaEvento` della prima: `Visita in studio, Anna Ferri, 09:00–10:00, da concludere`.
- [ ] **Passo 3:** eseguili (falliscono), implementa, rieseguili (verdi). `annullato` = solo contorno `--bd2`, testo `--fg3` barrato.
- [ ] **Passo 4: striscia.** Test: festività senza `bg-(--warn-bg)`, giorno chiuso senza `tratteggio-blocco` ma con lucchetto, puntino `bg-(--ev-video-fg)` se c'è un videoconsulto, e uno per le visite in studio e per i promemoria. Poi implementa. Sfondo di weekend e chiusure: `--agenda-domenica`; oggi resta menta.
- [ ] **Passo 5:** `npx vitest run src/utils/agendaStile.spec.ts src/components/dashboard` verde, `git add`.

### Task 2: ora corrente condivisa

**File:** crea `composables/useAdesso.ts` e `useAdesso.spec.ts`; modifica `views/DashboardView.vue:35,55-62,142`.

**Produce:** `useAdesso(): Readonly<Ref<Date>>`, `useMomento(): ComputedRef<Momento>`. Un solo timer per tutta l'app: parte con il primo componente che lo usa, si ferma con l'ultimo.

- [ ] **Passo 1: test** con `vi.useFakeTimers()`: dopo 60 s il valore cambia; da 23:59 a 00:00 `useMomento().value.oggi` passa al giorno dopo; `visibilitychange` con scheda visibile aggiorna subito; smontati tutti i componenti `vi.getTimerCount()` è 0.
- [ ] **Passo 2:** falliscono, implementa, verdi.
- [ ] **Passo 3: Dashboard.** `riepilogo` e «Prossimi impegni» usano `useAdesso`. Test in `DashboardView.spec.ts`: con una visita 09:00×60 la frase passa da «Oggi hai 1 visita.» a «Per oggi le visite sono finite.» portando l'orologio da 08:00 a 10:01, senza ricaricare. Il cambio di giorno in Dashboard non ricarica i dati: fuori ambito.
- [ ] **Passo 4:** `git add`.

### Task 3: spazi liberi, fasce di più giorni e filtro

**File:** crea `utils/spaziLiberi.ts`, `utils/fasceAgenda.ts`, `utils/filtroAgenda.ts` con i rispettivi `.spec.ts`.

**Produce:**
- `spaziLiberi(eventi: Appuntamento[], giorno: string, adesso: Momento): { inizioMin: number; fineMin: number; propostaMin: number }[]`, con `eventi` già passati da `eventiDelGiorno`
- `fasceDellaSettimana(appuntamenti: Appuntamento[], giorni: string[]): { a: Appuntamento; daIndice: number; aIndice: number; riga: number; continuaPrima: boolean; continuaDopo: boolean }[]`: indisponibilità a giornate intere e promemoria senza orario
- `type TipoVisibile = 'STUDIO' | 'VIDEO' | 'PROMEMORIA' | 'INDISPONIBILITA'`; `TIPI_VISIBILI: readonly TipoVisibile[]`; `filtraPerTipo(appuntamenti: Appuntamento[], visibili: ReadonlySet<TipoVisibile>): Appuntamento[]`; `etichettaFiltro(visibili: ReadonlySet<TipoVisibile>): string`

- [ ] **Passo 1: test di `spaziLiberi`** (oggi 2026-12-21, visite 09:00-10:00 e 12:00-13:00):

| Caso | Atteso (minuti) |
|---|---|
| ore 08:00 | un tratto 600-720, proposta 600 |
| ore 10:40 | 640-720, proposta 660 |
| ore 11:10 | nessuno: resta meno di un'ora |
| fine alle 10:15 | 615-720, proposta 630 |
| buco di 59 minuti / di 60 | nessuno / uno |
| in mezzo un promemoria o una visita annullata | come se non ci fosse |
| indisponibilità 10:00-11:00 in mezzo | 660-720 |
| visite sovrapposte 09:00-11:00 e 09:30-10:00 | il buco parte dalle 11:00 |
| giorno passato, o un solo impegno | nessuno |

- [ ] **Passo 2: test di `fasceDellaSettimana`** (21-27 dicembre): chiusura 24-26 → indici 3-5; chiusura 24 dicembre-6 gennaio → 3-6 con `continuaDopo`; la stessa nella settimana dopo → 0-6 con `continuaPrima` e `continuaDopo`; due chiusure sovrapposte → righe 0 e 1; due consecutive senza sovrapporsi → stessa riga; indisponibilità a orari → non compare; promemoria senza orario di mercoledì → 2-2.
- [ ] **Passo 3: test del filtro:** tutti visibili → `Filtra`; uno nascosto → `Filtra · 1 nascosto`; due → `Filtra · 2 nascosti`; senza `STUDIO` spariscono le `VISITA_STUDIO` e restano i videoconsulti.
- [ ] **Passo 4:** falliscono, implementa, verdi. `git add`.

### Task 4: ora già scritta nel dialog

**File:** modifica `components/agenda/AppuntamentoDialog.vue:50-56,154-185`; crea `AppuntamentoDialog.spec.ts`.

**Produce:** prop `oraIniziale?: string | null` (`HH:mm`).

- [ ] **Passo 1: test:** in creazione con `oraIniziale: '10:30'` il campo ora vale `10:30`, e chiudendo subito non compare la conferma di uscita; in modifica di un impegno delle 09:00 la prop è ignorata; con `'19:30'` e durata 60 il salvataggio mostra l'errore attuale e non chiama l'API; senza prop l'ora è vuota.
- [ ] **Passo 2:** falliscono, implementa in `inizializza()` prima di fissare `firmaBase`, verdi, `git add`.

### Task 5: barra unica e pagina

**File:** riscrivi `components/agenda/AgendaToolbar.vue`; crea `components/agenda/AgendaFiltro.vue` e `AgendaToolbar.spec.ts`; modifica `views/agenda/AgendaView.vue`, `AgendaView.spec.ts` e `utils/agenda.ts` (togli `FiltroAgenda`); elimina `AgendaLegenda.vue`.

**Usa:** Task 3 (filtro), Task 4 (`oraIniziale`).

**Produce:**
- `AgendaToolbar`: props `vista`, `riferimento`, `visibili: ReadonlySet<TipoVisibile>`; emit `update:vista`, `update:riferimento`, `update:visibili`, `nuovo: [tipo: TipoAppuntamento]`
- `AgendaFiltro`: `v-model:visibili`
- le viste emettono `dettaglio`, `azione` (solo Giorno), `nuovo: [data: string, ora?: string]` e `apriGiorno: [iso: string]` (Settimana e Mese)
- weekend e chiusure su fondo `--agenda-domenica`, festività con il solo nome in `--warn-fg`, in tutte le viste (Task 6-8)

- [ ] **Passo 1: test:** il menu vista emette `MESE`; il menu filtro ha quattro `menuitemcheckbox` con i nomi del §4.1 e resta aperto dopo un clic; «Mostra tutto» compare solo con qualcosa di nascosto; «Oggi» riporta alla data odierna; `h1` «Agenda» presente con classe `sr-only`; nessun `agenda-legenda`.
- [ ] **Passo 2: test in `AgendaView.spec.ts`:** `?evento=<id>` di un promemoria con i promemoria nascosti apre il dettaglio; `nuovo` con `('2026-12-22', '10:30')` apre il dialog con quei valori; aprendo poi «Nuovo appuntamento» dal menu l'ora è di nuovo vuota.
- [ ] **Passo 3:** falliscono, implementa, verdi. Barra e vista stanno in un solo riquadro, caricamento ed errore compresi. Sotto 640 px due righe come al §4.1.
- [ ] **Passo 4:** `git add`, compresa l'eliminazione della legenda.

### Task 6: Settimana

**File:** riscrivi `components/agenda/AgendaSettimana.vue`; modifica `utils/agenda.ts` (`PX_PER_ORA`); crea `components/agenda/OrarioVuoto.vue`, `AgendaSettimana.spec.ts`, `utils/agenda.spec.ts`.

**Usa:** `useMomento`, `fasceDellaSettimana`, `classiAspetto`, `iconaTipo`, `etichettaEvento`.

**Produce:** `minutoDaPosizione(offsetY: number): number` in `utils/agenda.ts`, arrotondato alla mezz'ora precedente e limitato tra 420 e 1170; `OrarioVuoto` (sfondo cliccabile di una colonna, anteprima dell'ora, `emit('scegli', ora: string)`, `aria-hidden`), usato anche dal Giorno.

- [ ] **Passo 1: test:** `minutoDaPosizione(0)` = 420, `(63)` = 450, `(64)` = 480, `(5000)` = 1170, `(-5)` = 420.
- [ ] **Passo 2: test della vista:**
  - chiusura 24-26: un solo `agenda-evento-<id>`, nella fascia e non nelle colonne
  - quattro promemoria senza orario lo stesso giorno: due righe e «altri 2», che emette `apriGiorno`
  - clic sulla colonna del 22 a metà delle 10: emette `nuovo` con `('2026-12-22', '10:30')`; clic su un impegno: solo `dettaglio`
  - visita 19:30×60 e promemoria delle 06:30: visibili dentro la griglia
  - nessun `appuntamento-menu` nella vista
  - visita da 15 minuti: una riga con ora e nome
- [ ] **Passo 3:** falliscono, implementa, verdi. Scorrimento interno con intestazione e colonna delle ore `sticky` e altezza minima 480 px. Posizione iniziale solo al montaggio e al cambio di settimana, mai quando cambiano solo gli appuntamenti. Impegni come `<button>` con `aria-label` da `etichettaEvento`.
- [ ] **Passo 4:** `git add`.

### Task 7: Giorno

**File:** riscrivi `components/agenda/AgendaGiorno.vue`; crea `components/agenda/DaFareOggi.vue`, `AgendaGiorno.spec.ts`; modifica `utils/agenda.ts`.

**Usa:** `spaziLiberi`, `OrarioVuoto`, `impaginaSovrapposizioni`, `daConcludere`.

**Produce:** `stileAffiancato(corsia: number, corsie: number)` in `utils/agenda.ts`: larghezze uguali fino a tre corsie, da quattro il risultato di `stileCorsia`.

- [ ] **Passo 1: test** (oggi, ore 10:30; visite 09:00, 11:00, 15:00, da 60 minuti):
  - «Avvia visita» compare una volta, su quella delle 11:00; con la prima 10:00-11:00 in corso, su quella; in un altro giorno mai
  - la visita delle 09:00 mostra «da concludere»
  - «Libero 12:00–15:00» è un pulsante ed emette `nuovo` con `(giorno, '12:00')`; con `filtroAttivo` non c'è
  - «Da fare oggi» assente senza promemoria senza orario
  - giorno vuoto: «Nessun impegno» e «Nuovo appuntamento»; con filtro attivo il testo cita gli impegni nascosti
  - chiusura a giornata intera: fascia in cima e griglia ancora cliccabile
  - tre visite sovrapposte: larghezza 33,33% ciascuna
- [ ] **Passo 2:** falliscono, implementa, verdi. «Da fare oggi» a destra da `lg`, sopra la linea oraria sotto. Il menu «…» resta qui.
- [ ] **Passo 3:** `git add`.

### Task 8: Mese

**File:** riscrivi `components/agenda/AgendaMese.vue`; crea `AgendaMese.spec.ts`; modifica `assets/main.css` (togli `tratteggio-blocco`) e `utils/agendaStile.ts` (togli `classiEvento`).

- [ ] **Passo 1: test:** 3 impegni → tre righe e nessun «altri»; 4 → due righe e «altri 2», che emette `apriGiorno`; chiusura di tre giorni nella stessa settimana → una fascia sola, che conta come una riga; chiusura a cavallo di due settimane → una fascia per settimana; nessun testo «visite» visibile ma presente nell'`aria-label` del giorno; clic sulla cella → `apriGiorno`, clic su un impegno → `dettaglio`.
- [ ] **Passo 2:** falliscono, implementa con `fasceDellaSettimana` per ogni riga di sette giorni (solo indisponibilità: i promemoria senza orario restano righe del giorno), verdi. Numeri dei giorni di altri mesi in `--fg3`, senza `opacity`. Sotto 768 px fino a tre puntini.
- [ ] **Passo 3:** `grep -rn "tratteggio-blocco\|classiEvento\|FiltroAgenda" src` → nessun risultato. `git add`.

### Task 9: verifica e wiki

- [ ] `npx vue-tsc --noEmit` e `npx vitest run` → puliti (534 test prima di questo piano).
- [ ] Nel browser con l'account di prova, 21-27 e 28 dicembre-3 gennaio: tre viste a 1440, 768 e 375 px, chiaro e scuro; chiusura natalizia, nomi lunghi, sovrapposizioni; creazione da orario vuoto e da «Libero»; Tab su impegni e menu; intestazione ferma durante lo scorrimento; Dashboard. Nessun errore in console.
- [ ] Wiki: nuova `decisioni/0015-ridisegno-agenda.md`, aggiornate `0009` (colori degli impegni), `index.md`, `stato.md`, `log.md`. Nessun commit.
