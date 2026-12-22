# Nuova veste dell'app, piano

Direzione: [ui-review-2026-12-22-direzione](../../ui-review-2026-12-22-direzione.md). Confermata da Andrea il 22 dicembre 2026 **con tutte e tre le aggiunte** e queste correzioni, che prevalgono sui bozzetti:

- **Barra laterale staccata** com'è oggi (isola arrotondata), non a tutta altezza.
- **Header com'è oggi**: titolo e «Torna a…» restano nel contenuto.
- **Nuova visita**: tutti i campi della stessa altezza e dello stesso carattere; nei bozzetti altezza e peso erano più grandi.
- **Niente doppi scroll**, né verticali né orizzontali: l'unico contenitore che scorre è `main`; da controllare a ogni misura.
- **Le funzioni restano le stesse** ([inventario](../../ui-review-2026-12-22-inventario-funzioni.md)).

Solo `frontend-professionisti`. Nessun test nuovo senza chiederlo; si aggiornano le aspettative esistenti. Il lavoro resta fuori dallo staging finché Andrea non committa quello già pronto.

1. Difetti (sezioni 4, 5 e 7 della relazione), compresa la barra compressa in automatico tra 1024 e 1279 px.
2. Caratteri: Archivo per titoli e numeri senza corsivo, Fraunces solo nel nome «Hexis». Colori invariati; contrasto delle voci minori della barra.
3. Dashboard: `GiornataTimeline.vue` nella fascia.
4. Nuova visita: dati principali su una riga da `xl`, campi uniformi.
5. Scheda paziente: indicatori e curva nella fascia (`PercorsoPaziente.vue`), piani sotto lo stesso asse.
6. Pazienti: colonna del tempo da `lg`.
7. Prova nel browser a 1440, 1280, 1024, 768 e 375 px, chiaro e scuro; suite; wiki.

## Stato

Al 22 dicembre 2026 (handoff) **nessun punto è iniziato**: solo lettura del codice. Percorsi relativi a `frontend-professionisti/src/`.

## Appunti dalla lettura del codice

**Scroll.** `AppShell.vue`: `h-screen overflow-hidden`, scorre solo `<main class="relative flex-1 overflow-y-auto …">` (`relative` evita il secondo scroll dato dagli `sr-only`: non toglierlo). Punti da guardare:
- `components/pazienti/RiepilogoVisitaPrecedente.vue`: da `lg` è affiancato ma ha `lg:max-h-[calc(100vh-3rem)]` e un `overflow-y-auto` interno, quindi **due barre verticali vicine in Nuova visita**. È il candidato principale per il rilievo di Andrea. Il massimo non tiene conto dell'header.
- Di lato, sotto `xl`: tabelle di Pazienti, Piani (`overflow-x-auto xl:overflow-x-visible`), Alimenti, Confronto (`min-w-140`), piani precedenti (`min-w-150`), pasti dell'editor (`min-w-185`).
- Agenda Giorno e Settimana scorrono nel loro riquadro (`data-test="giorno-scorrimento"`, `data-test="settimana-scorrimento"`): verificare che `main` non scorra insieme.
- Finestre, menu, notifiche e ricerca hanno uno scroll interno voluto.

**Editor** (`views/pianiAlimentari/PianoAlimentareFormView.vue`): griglie `sm:grid-cols-[200px_1fr]` (Macro, ~1670) e `[180px_1fr]` (Pasti, ~1792) da portare a `minmax(0,1fr)`; giorni con `opacity-75` (~1691, ~1811); `kcalGiorno` (~765); `h1` solo nel ramo senza paziente (~1359), manca nell'editor vero (il nome è un `Input`, ~1390); alimenti tagliati senza `title` (~1578, ~1893). Fino a 767 px le righe compatte ci sono già (`righe-pasto-mobile`, `md:hidden`): si può estenderle al tablet, ma **aggiungendo zuccheri, fibra, ferro e calcio**, che ora stanno solo in tabella. Le schede Pasti/Macro/Esempi sono `<button>` nativi con scroll di lato nascosto (~1451).

**Nuova visita** (`components/pazienti/DatiVisitaForm.vue`): oggi i quattro campi hanno già i componenti normali; basta la griglia su una riga, senza ingrandire altezza e peso. Il BMI va allineato all'altezza dei campi. Sezioni in ordine: note, `BiaCaricamento`, plicometria, circonferenze (due `Accordion` separati). `modificato()` e gli `id` dei campi non cambiano.

**Dashboard** (`views/DashboardView.vue`): `agendaOggi` ha già i dati per la giornata, nessuna richiesta in più. Griglia `lg:grid-cols-[minmax(0,1fr)_340px]` da spostare a `xl`. Casi: giornata vuota o finita, visite sovrapposte, promemoria senza orario, indisponibilità, caricamento, errore. Restano «Apri l'agenda», menu «Nuovo», settimana, contatori, Da fare, pazienti da richiamare, avviso sicurezza.

**Caratteri**: `font-heading` in circa 46 file; togliere `italic` solo dai titoli. «Hexis» sta in `AppSidebar.vue`, `AppHeader.vue` (mobile) e `AccessoLayout.vue`. `PianoStampa.vue` (264, 278, 334) usa Fraunces per la stampa: non deciso, lasciarlo com'è.

**Barra compressa tra 1024 e 1279 px**: la scelta dell'utente (`hexis-sidebar-compressa` in sessionStorage) prevale; c'è un test in `AppShell.spec.ts`.

**Liste**: `useVistaLista` mostra la tabella da `md`; su tablet valutare le schede sotto `xl` oppure meno colonne, senza perdere dati.
