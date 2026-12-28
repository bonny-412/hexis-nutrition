# Secondo giro con due agenti, 26 dicembre 2026

Due agenti con la skill `frontend-design` hanno riprovato le correzioni del [primo giro](ui-review-2026-12-22-giro-agenti.md), usato i flussi mai provati e giudicato ogni pagina: è chiara? è accattivante e moderna? Claude ha riprodotto i difetti segnati «verificato». **Corretti tutti i difetti, D1-D12 (26 dicembre 2026); fatte anche tutte le proposte, P1-P8. Fatte anche le nove rifiniture (28 dicembre 2026).**

Provato in Chrome su `hexis_test`, con un account pieno (77 pazienti, giornata affollata) e uno vuoto. Relazioni complete e foto in `.superpowers/giro-agenti-2026-12-26/` (`a-` chiarezza e flussi, `b-` aspetto e volumi), solo sul PC di Andrea. Percorsi relativi a `frontend-professionisti/src/`, salvo dove è scritto `backend`.

## Esito in breve

- **Primo giro**: 15 lavori su 16 a posto (B1-B5, C1-C4, V1-V6). **C5 a metà**: la data si scrive, ma vedi D2, D3 e D8. V6 ha una sbavatura, D9.
- **Flussi**: 2FA completo, reset password, archiviazione e ripristino funzionano. Con il server in errore i dati scritti restano nelle form.
- **Un difetto serio**, D1: può restare salvata una misura sbagliata.
- **Aspetto**: un prodotto solo, a due velocità. Riconoscibile dove si vedono i dati del mestiere, generico in moduli ed elenchi, soprattutto sul telefono.

## Difetti

| # | Gravità | Cosa succede | Dove | Verifica |
|---|---|---|---|---|
| D1 | **Seria, corretta** | La risposta di un salvataggio si perde, si corregge un valore e si salva di nuovo: «Visita registrata», ma resta il valore vecchio (scritto 86, salvato 68) | `views/pazienti/VisitaFormView.vue:63` tiene la stessa chiave; `backend` `IdempotenzaFilter.java` ripete la prima risposta senza confrontare il contenuto. Stesso meccanismo per paziente, appuntamento, alimento e nota (dedotto dal codice). Il piano salva il valore nuovo | Verificato sull'API |
| D2 | Fastidio, corretto | Campo data: appena la data è completa, o cancellando una cifra, il fuoco passa all'icona del calendario e i tasti si perdono | `components/ui/date-picker/DatePicker.vue`, `watch` su `modelValue` che chiude il calendario anche mentre si scrive | Verificato |
| D3 | Fastidio, corretto | Arrivando con Tab in una data già piena non si riesce a scrivere (`maxlength` 10, cursore in fondo) | stesso file: selezionare il testo al fuoco | Agente A |
| D4 | Fastidio, corretto | «Modifica dati anagrafici»: Esc, Annulla e X buttano il testo scritto senza chiedere, a differenza delle altre form | `components/pazienti/ModificaPazienteDialog.vue:205`, `:318` | Letto nel codice |
| D5 | Fastidio, corretto | Pazienti a schede (e quindi sul telefono): una bozza si legge «Piano Abate», come un piano in uso | `views/pazienti/PazientiListView.vue:515`, nota mostrata solo se in scadenza | Verificato |
| D6 | Fastidio, corretto | Una visita si può registrare con una data futura e diventa «Peso attuale» | `components/pazienti/DatiVisitaForm.vue:319`, `backend` `VisitaRequest.java` | Verificato sull'API |
| D7 | Fastidio, corretto | Se il piano o i dati di «Nuova visita» non si caricano: una riga rossa in una pagina vuota, senza «Riprova» né ritorno | `PianoAlimentareFormView.vue`, `VisitaFormView.vue` | Verificato nelle foto |
| D8 | Rifinitura, corretta | Data incompleta, inesistente o futura: errore solo al salvataggio. «1/3/1990» diventa «13/19/90» | `DatePicker.vue` | Agente A |
| D9 | Fastidio, corretto | Editor, da 640 px in su: sopra la riga del giorno fissa restano visibili 16 px di pasti | `PianoAlimentareFormView.vue:1820`, `sticky top-0`; sul telefono già corretto | Verificato |
| D10 | Fastidio, corretto | 1024 px con barra laterale aperta: in Pazienti e Piani il menu «⋯» finisce fuori vista | `PazientiListView.vue:525`, `components/ui/table/Table.vue:13` | Verificato |
| D11 | Fastidio, corretto | Nome di piano lungo tagliato anche a 1440 px, pure in sola lettura | `PianoAlimentareFormView.vue`, `Input` del nome | Verificato |
| D12 | Fastidio, corretto | Senza pazienti, «Nuovo piano» e «Nuova visita» dicono solo «Nessun paziente trovato», senza «Nuovo paziente» | `components/pazienti/SelezionaPazienteCombobox.vue:237` | Verificato |

**Rifiniture, tutte fatte** (28 dicembre 2026): matita da sola a capo con un nome lunghissimo; valore di picco non scritto nella curva a 375; stampa degli Esempi con una seconda pagina quasi vuota; il puntino delle notifiche pulsa anche con movimento ridotto (`AppHeader.vue:59`); fuoco perso dopo ripristino del paziente, attivazione del piano e passaggi del 2FA; il piano di un paziente archiviato resta modificabile senza dirlo; «Nuovo appuntamento» dalla scheda lascia in Agenda; «Nessun altro impegno» quando non ce n'è nessuno; «resettare i filtri» quando si è solo cercato.

**D7, D9-D12, corretti**:
- D7: piano, piano da duplicare e visita che non si caricano mostrano «Riprova» e il link per tornare indietro. Se non esistono, solo il link.
- D9: la riga del giorno si ferma a filo dell'header, senza pasti visibili sopra.
- D10: le iniziali nelle tabelle di Pazienti e Piani compaiono solo da 1280 px; sotto, il menu «⋯» resta visibile anche con la barra laterale aperta.
- D11: il nome lungo del piano va a capo.
- D12: senza risultati, «Nuovo piano» e «Nuova visita» propongono «Nuovo paziente», anche da tastiera. In agenda no: si perderebbe l'appuntamento che si sta scrivendo.

**D4 e D5, corretti**: con modifiche non salvate, Esc, Annulla e X chiedono «Uscire senza salvare?» come in agenda. Nelle schede dei pazienti sotto il nome del piano c'è sempre la stessa nota della tabella («bozza, non ancora attivato», «scade tra 36 giorni», «concluso da 2 giorni»). Il resto di P3 non è stato toccato.

**D6, corretto**: nel calendario della visita i giorni futuri sono spenti; il server li rifiuta con 400, contando «oggi» sull'ora italiana. Una visita futura già registrata si apre, e al salvataggio chiede di correggere la data.

**Campo data, corretto** (D2, D3, D8): scrivendo il cursore resta nel campo; arrivando con Tab il testo è selezionato e si sovrascrive; `1/3/1990` e `5.12.1988` sono accettate; una data inesistente o non ammessa dà subito l'errore, una a metà quando si esce. Il calendario si chiude uscendo dal campo.

**D1, corretto**: con la chiave si registra l'impronta del contenuto (V45). Stesso contenuto: si ripete la risposta. Contenuto diverso: il server risponde `409` con ciò che ha già creato e la form vi applica la correzione. Vale per visita, paziente, appuntamento, alimento, nota e piano. Corretto anche un caso vicino: cambiando la data della visita o riconfermando una sovrapposizione si restava bloccati su un errore.

## Le pagine, voto da 1 a 5

Dove ci sono due voti: computer / telefono.

| Pagina | Chiara | Accattivante | Moderna |
|---|---|---|---|
| Scheda, Panoramica | 4 / 3 | 5 | 5 |
| Scheda, Confronto | 4 | 4 | 5 |
| Editor, macronutrienti | 5 / 4 | 4 | 4 |
| Editor, pasti | 4 / 3 | 4 | 4 |
| Agenda, settimana | 4 / 3 | 4 | 4 |
| Dashboard | 4 / 3 | 4 | 4 |
| Piano stampato | non votata | 4 | 4 |
| Login | 5 | 3 | 4 |
| Agenda, giorno | 5 | 3 | 4 |
| Piani, elenco | 5 | 3 | 4 |
| Scheda, Piani | 5 | 3 | 4 |
| Editor, esempi | 5 / 4 | 3 | 4 |
| Pazienti, tabella | 5 | 3 | 4 |
| Nuova visita | 4 | 3 | 4 |
| Notifiche | 4 | 3 | 4 |
| Finestre di dialogo | non votata | 3 | 4 |
| Alimenti | 3 | 3 | 4 |
| Agenda, mese | 4 / 3 | 3 | 3 |
| Scheda, Storico | 5 | 2 | 3 |
| Nuovo paziente | 4 | 2 | 3 |
| Impostazioni | 4 | 2 | 3 |
| Pazienti, schede | 3 (telefono) | 2 | 3 |

## Proposte, in ordine di effetto

Tutte rifiutabili. Palette, caratteri, header e barra laterale non cambiano.

1. **P1. Dashboard sul telefono.** **Fatta il 26 dicembre 2026.** Indicata da entrambi gli agenti. La fascia di oggi diventa blocchi senza nome: al suo posto i prossimi tre impegni con ora e nome. «Da fare» sale subito sotto.
2. **P2. Scheda paziente sul telefono.** **Fatta il 26 dicembre 2026**, nella versione «un indicatore alla volta» scelta da Andrea. Indicata da entrambi. La testata riempie lo schermo: farla compatta fuori dalla Panoramica e mostrare le quattro sezioni come schede invece del menu a tendina.
3. **P3. Pazienti a schede.** **Fatta il 26 dicembre 2026.** Con D5: stato del piano sempre scritto, prossima visita in evidenza, niente voci vuote.
4. **P4. Storico visite.** **Fatta il 26 dicembre 2026.** Un solo livello di riquadro, colonne separate da linee, BIA in una riga.
5. **P5. Nuovo paziente e Modifica dati.** **Fatta il 26 dicembre 2026.** Tre gruppi: chi è, contatti, salute e abitudini. Campi della stessa dimensione.
6. **P6. Elenchi sul telefono.** **Fatta il 26 dicembre 2026.** In Pazienti il primo risultato è salito di circa 80 px. «Nuovo» accanto al titolo e niente sottotitolo: il primo risultato sale di circa 140 px.
7. **P7. Parole più chiare.** **Fatta il 26 dicembre 2026.** «kcal per 100 g» e «BDA» spiegato in Alimenti, «Prima» e «Dopo» nel Confronto, stesso ordine dei macro nell'editor, BIA «in arrivo» già nel titolo, «11 di oggi da concludere».
8. **P8. Barra «Salvato / Chiudi» sul telefono.** **Fatta il 26 dicembre 2026.** Occupa circa 110 px: metterla su una riga sola. L'agente A proponeva di toglierla, ma «Chiudi» senza modifiche è una scelta di Andrea del 28 novembre 2026.

**Novità, decise da Andrea il 26 dicembre 2026**: sì a «Cambia password», Dashboard vuota e blocco «3 visite»; no alla ricerca con singolare e plurale. Fatte tutte e tre il 28 dicembre 2026. L'elenco proposto: ricerca alimenti che capisce singolare e plurale («mela» oggi propone Melagrane); «Cambia password» in Impostazioni; in Agenda settimana un blocco «3 visite» quando le sovrapposizioni tagliano i nomi; Dashboard vuota che propone «Nuovo paziente».

## Ordine consigliato

1. ~~D1~~, fatto.
2. ~~Campo data (D2, D3, D8, chiude C5) e D6~~, fatto.
3. ~~D4, D5, D7, D9-D12~~, fatti. Fatta anche P3.
4. ~~P1 e P2, il telefono~~, fatti.
5. ~~P4-P8~~, fatte. Fatte anche le tre novità approvate e le nove rifiniture.

## Non provato

Google, telefono vero, Safari e Firefox; notifiche push e di altri giorni; errori del server su alimenti, note ed eliminazioni; tema scuro a 1024 e 768; stampa su carta.
