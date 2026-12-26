# Giro dell'app con due agenti, 22 dicembre 2026: lavori da fare

Due agenti con la skill `frontend-design` hanno usato tutta l'area professionista, uno guardando la chiarezza e l'altro l'impatto visivo. Claude ha poi ricontrollato i punti. **Andrea li ha messi tutti tra le cose da fare il 22 dicembre 2026.** 

**Stato al 26 dicembre 2026**: fatti anche B5, C2 e V6, in staging. Fatto anche il [secondo giro](ui-review-2026-12-26-secondo-giro.md).

**Stato al 23 dicembre 2026** (committato, `2275aec`): fatti il blocco 1 (B1-B4, C1, C3, C5, V3 e V5), il blocco 2 (C4 e V4) e il blocco 3 (V1 e V2), in staging, da committare. Da fare, in quest'ordine: B5 (trovato il 23 dicembre), C2 e V6.

Provato su `hexis_test` dopo la nuova veste (`ecee61b`), soprattutto a 1440 px, con controlli a 768 e 375 px, in chiaro e scuro. Le foto stanno in `.superpowers/giro-agenti-2026-12-22/` (`a-` chiarezza, `b-` impatto visivo), solo sul PC di Andrea.

Percorsi relativi a `frontend-professionisti/src/`, salvo dove è scritto `backend`. I numeri di riga sono del 22 dicembre 2026.

## Ordine consigliato

1. Bug (B1-B4), C1 e gli interventi piccoli: C3, C5, V3, V5. *Fatto.*
2. C4 e V4 insieme: riguardano entrambi le visite da concludere. *Fatto.*
3. V1 e V2, scheda paziente. *Fatto.*
4. **B5**, appuntamento che resta aperto. *Fatto.*
5. C2 (*fatto*) e poi V6 (*fatto*, dopo il bozzetto approvato), editor del piano.

## Bug

| # | Cosa succede | Dove | Verifica |
|---|---|---|---|
| B1 | Si salva un paziente nato in una data futura («0 anni») | `backend`: `CreaPazienteRequest.java:19` e `AggiornaPazienteRequest.java:18` hanno solo `@NotNull`. Lato app vedi C5 | Salvato da un agente; controllo assente nel codice |
| B2 | Svuotando l'obiettivo calorico di un piano salvato il suggerimento è «1760.34» | `views/pianiAlimentari/PianoAlimentareFormView.vue:1503`, `String(suggerimentoObiettivo.kcal)`: arrotondare, le calorie sono intere in tutta l'app. Guardare anche il testo della «i» (righe 370-380) | Foto `a-piano-kcal-vuoto` |
| B3 | «Sostituisci alimento» ha un doppio scroll | `components/pianiAlimentari/SostituisciAlimentoDialog.vue:172` e `:225`, due `overflow-y-auto` uno dentro l'altro | Visto da un agente a 1440×900; i due contenitori sono nel codice |
| B4 | Alla ricarica lo schermo resta bianco, anche in tema scuro, finché il server non risponde | `main.ts`: `router.isReady()` aspetta il ripristino della sessione prima di `app.mount`. Serve almeno lo sfondo del tema, meglio la struttura della pagina | Visto da un agente trattenendo le risposte; con un server veloce dura poco |
| B5 | *Fatto il 26 dicembre 2026, regole in [0007](../wiki/decisioni/0007-appuntamenti-e-visite-registrate.md).* Una visita registrata da «Nuova visita» non conclude l'appuntamento dello stesso giorno: resta tra le visite da concludere e, premendo lì «Avvia visita», se ne registra una seconda | `views/pazienti/VisitaFormView.vue`: `appuntamentoId` arriva solo da «Avvia visita» o scegliendo una visita di oggi nel campo del paziente. Proposta, da confermare con Andrea: se il paziente ha un appuntamento ancora programmato nella data della visita, il form lo collega da solo, lo dice con una riga e permette di scollegarlo. Da decidere: più appuntamenti nello stesso giorno, e il cambio di data nel form | Riprodotto su `hexis_test` il 23 dicembre 2026: visita salvata, appuntamento ancora `PROGRAMMATA` |

## Più chiara

**C1. Ricerca per più parole.** *Piccolo o medio.*
«Ferri» trova Anna Ferri, «Anna Ferri» zero risultati. «Pollo petto» zero, pur esistendo «Pollo, petto, senza pelle». Cercare ogni parola, in qualsiasi ordine: tutte devono esserci, ognuna in uno qualunque dei campi.
`backend`: `PazienteSpecifications.java:48`, `PianoAlimentareSpecifications.java:40`, `AlimentoSpecifications.java:22` e l'ordinamento per pertinenza (`:34`), da mantenere. Tenere l'escape di `TestoLike`. Riguarda anche Ctrl+K, scelta del paziente e «Aggiungi alimento», che usano le stesse ricerche: riprovarli tutti.

**C2. Inserire più alimenti senza riaprire la finestra.** *Medio. Fatto il 26 dicembre 2026.*
La finestra si chiude a ogni scelta e mette 100 g da correggere poi in tabella: 20 alimenti sono 20 aperture. Chiedere i grammi nella finestra e offrire «Aggiungi e continua», con il cursore di nuovo nella ricerca. `components/pianiAlimentari/AggiungiAlimentoDialog.vue:97` e `:118`. Per i grammi seguire la convenzione dei campi numerici (virgola italiana, mai `type="number"`).

**C3. «Attiva piano» visibile.** *Piccolo.*
In una bozza sta solo nel menu «⋯» (`PianoAlimentareFormView.vue:1415`). Farne un pulsante shadcn accanto allo stato o a «⋯». Conservare il caso «inizio futuro», in cui è disattivato e dice da quando si può, e la conferma esistente.

**C4. Visite da concludere in Dashboard.** *Piccolo o medio.*
A fine giornata dice «Per oggi le visite sono finite» anche con tre visite da concludere. `utils/riepilogoOggi.ts:27-42` conta solo quelle non ancora finite; `daConcludere`, già usato in `utils/agendaStile.ts`, dà il dato. Dirlo nella frase. Portarle anche in «Da fare»: approvato da Andrea il 23 dicembre 2026.

**C5. Data di nascita digitabile, fino a oggi.** *Piccolo.*
Oggi è solo calendario, parte dal mese corrente e arriva al 2036. `DatePicker` ha già `digitabile` e `max`: usarli in `views/pazienti/PazienteNuovoView.vue:301` e `components/pazienti/ModificaPazienteDialog.vue:247`, con errore live. Si completa con B1.

## Più accattivante e moderna

**V1. Confronto visite.** *Medio.* Indicato da entrambi gli agenti.
Ogni coppia di barre è scalata sul proprio massimo (`components/pazienti/ConfrontoBarChart.vue:46`), quindi sembrano tutte uguali; metà della card Plicometria resta vuota e le variazioni sono in fondo. Una riga per misura con i due valori e una barra della differenza che parte da zero (`b-p01-confronto-l`). Decidere nel progetto: scala per unità di misura; colori coerenti con gli obiettivi direzionali già presenti e con la [decisione 0010](../wiki/decisioni/0010-toni-di-stato-badge-e-avatar.md); se la tabella sotto serve ancora o si fonde con le righe, senza perdere dati. Resta il punto di partenza sulle ultime due visite.

**V2. Panoramica senza il grafico BMI.** *Medio.*
Ripete la curva della fascia, che mostra il BMI premendo il suo indicatore. Toglierlo (`components/pazienti/PazienteTabPanoramica.vue:84`) e dare lo spazio alla Composizione corporea, che disegna variazioni % ma etichetta valori assoluti: aggiungere la linea dello zero e la variazione a fine serie (`b-p01-l-tutta`).

**V3. Scadenze vicine in ambra.** *Piccolo.*
«scade tra 2 giorni» è grigio come un'email (`views/pazienti/PazientiListView.vue:102`). Soglia proposta: 7 giorni, come le scadenze in «Da fare». Guardare anche l'elenco Piani e la vista Schede.

**V4. Agenda, passate e da concludere.** *Piccolo o medio.*
Sono dello stesso grigio. Le passate tengono una tinta chiara del loro tipo, quelle da concludere hanno un segno ambra. `utils/agendaStile.ts`, le tre viste e la legenda (`b-agenda-l`, `b-ag-giorno-l`). Vedi [decisione 0015](../wiki/decisioni/0015-ridisegno-agenda.md), da aggiornare.

**V5. Rifiniture.** *Piccolo.*
- I messaggi di conferma coprono ricerca, notifiche e profilo: `App.vue:50`, `position="top-right"`. In basso urterebbero la barra Annulla/Salva: spostarli in alto al centro o sotto l'header. Un agente segnala anche che usano un carattere diverso da Figtree.
- La voce attiva della barra laterale diventa verde oliva in chiaro: `assets/main.css:105`, `--side-act-bg` lime al 16%. Provare la tinta petrolio già usata in scuro (riga 232). La barretta lime e la struttura restano.
- Aloni sfumati nel login: `components/auth/AccessoLayout.vue:9-10`, da togliere.

**V6. La settimana del piano.** *Fatto il 26 dicembre 2026.*
Nell'editor sette colonne, una per giorno, con le calorie rispetto all'obiettivo e i tre macro nei colori dei grafici; si clicca il giorno per modificarlo. Sostituisce l'elenco dei giorni e la tessera Energia. Proteine, carboidrati e grassi del giorno, micronutrienti e campi dell'obiettivo devono restare. Da risolvere nel bozzetto: tablet e telefono, la modalità Macronutrienti (anch'essa ha i giorni) e gli Esempi (che non li hanno).

*Bozzetto approvato da Andrea il 26 dicembre 2026*: `.superpowers/giro-design/v6-settimana-piano.html` (solo sul PC di Andrea; sorgente e generatore accanto).
- **Un pannello solo**: la fascia con date e obiettivo diventa la testata della settimana. L'obiettivo scritto lì è la linea tratteggiata che attraversa i sette giorni. La barra di un giorno è alta quanto le sue kcal, divisa per l'energia di proteine, carboidrati e grassi; sotto, kcal e differenza dall'obiettivo in colore neutro.
- **Riga del giorno**: frecce, energia, proteine, carboidrati e grassi; resta in vista scorrendo i pasti. Sostituisce le quattro tessere. Micronutrienti e pasti come oggi, più larghi perché l'elenco dei giorni non c'è più.
- **Macronutrienti**: stesso grafico con i target; senza riga del giorno, che ripeterebbe i campi. **Esempi**: solo la fascia. **Telefono**: le sette colonne sostituiscono il menu dei giorni.
- **Costo**: a 1440 px i pasti iniziano circa 120 px più in basso di prima.
- **Fatto** con `SettimanaPiano.vue`, `RigaGiornoPiano.vue` e `utils/settimanaPiano.ts`. Rispetto al bozzetto: sul telefono, se il piano è già salvato, la partenza sta in una riga piccola e obiettivo e fine piano sono affiancati (chiesto da Andrea); in un piano nuovo la fine resta sotto. A 768 px la riga del giorno è su due righe.
- **Telefono, rifatto lo stesso giorno** (sotto 640 px): sette colonne erano troppo piccole e attaccate. Tra tre alternative (`.superpowers/giro-design/v6-telefono.html`) Andrea ha scelto «un giorno alla volta»: iniziali dei giorni con un trattino di riempimento (con un pezzetto in più se si supera l'obiettivo), poi il giorno aperto in grande con una barra a tutta larghezza e i grammi. Quando il pannello esce dallo schermo compare una riga sottile con giorno, kcal e frecce (`RigaGiornoSottile.vue`).

## Vincoli di Andrea

Funzioni invariate, novità da segnalare come rifiutabili; barra laterale staccata e header come oggi; campi della stessa dimensione; mai doppi scroll; niente colonna del tempo in Pazienti; ricerca e filtri senza card; pulsanti shadcn; palette e caratteri invariati. Prima di scrivere test nuovi, chiedere. I commit li fa Andrea.

## Da non rifare

- «Nuova visita» e «Nuovo piano» sembrano vuote nelle foto `a-visita` e `a-pianonuovo`: è un effetto dello script. Propongono già le visite recenti e, in Nuova visita, quelle di oggi.
- Gli zeri nelle colonne dei micronutrienti dell'editor vengono dai dati di prova.

## Non provato

2FA completo, Google, reset password, notifiche con contenuto, archiviazione del paziente, errori del server, 1024 px, dispositivi veri, Safari e Firefox.

## Dopo le correzioni: secondo giro con gli agenti

Deciso da Andrea il 22 dicembre 2026. Si fa **quando tutti i punti di questo documento sono corretti**, non prima: così il giro verifica anche le correzioni.

- **Permesso**: gli agenti possono **inserire, modificare e cancellare i dati**. Usare account di prova su `hexis_test`, uno per agente, con il kit in `.superpowers/kit-prova/LEGGIMI.md`.
- **Prima parte**: riprovare uno per uno B1-B5, C1-C5 e V1-V6.
- **Seconda parte**: completare i flussi non ancora provati. 2FA dall'attivazione ai codici di recupero, Google, reset password, notifiche con contenuto, archiviazione del paziente, uso da sola tastiera, dispositivi veri.
- **Dati**: un account pieno, con molti pazienti, visite, piani e impegni, per vedere liste lunghe, paginazione, nomi lunghi e giornate affollate. Il kit oggi crea 12 pazienti: va ampliato.
- **Serve Andrea** per l'accesso e il consenso a Google e per i dispositivi veri: gli agenti possono solo emularli.
