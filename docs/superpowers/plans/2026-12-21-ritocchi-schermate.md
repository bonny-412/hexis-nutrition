# Ritocchi alle altre schermate — piano di implementazione

> **Per chi esegue:** SKILL RICHIESTA: superpowers:subagent-driven-development oppure superpowers:executing-plans, un task alla volta. Caricare anche `frontend-design:frontend-design`.

**Obiettivo:** otto ritocchi approvati da Andrea il 21/12/2026, dopo aver rivisto le schermate fuori dall'agenda.

**Architettura:** solo frontend professionisti, nessuna API nuova. Si parte quando i piani [agenda](2026-12-21-agenda-ridisegno.md) ed [eventi Google](2026-12-21-eventi-google-coerenti.md) sono riuniti nel progetto.

**Spec:** questo documento; è un giro di rifiniture e non ha un design a parte.

## Vincoli globali

- **Nessun `git commit`**: li fa solo Andrea. `git add` dei soli file del task.
- Percorsi relativi a `frontend-professionisti/src/`. Pulsanti sempre `Button` di shadcn; nessun esadecimale nei componenti; kcal intere.
- I `data-test` esistenti restano. Ogni modifica va vista in chiaro e in scuro a 1440, 768 e 375 px.

## Attenzioni per la revisione

1. Filtri arrivati dall'indirizzo o rimasti attivi con il pannello chiuso: il numero sul pulsante deve dirlo.
2. Paziente con visite ma ultima visita senza misure, mentre le precedenti le hanno: non va detto «mai registrate».
3. Paziente archiviato: nessun invito ad aggiungere misure.
4. Campi trasparenti in errore o non modificabili: il segno di errore resta visibile anche nel tema scuro.
5. Valori lunghi nella riga dei micronutrienti (calcio a quattro cifre) su telefono: vanno a capo, non si tagliano.

---

### Task 1: scheda di un paziente con poche misure

**File:** `components/pazienti/PazienteTabPanoramica.vue`, `PlicometriaCard.vue`, `CirconferenzeCard.vue`, `views/pazienti/PazienteDettaglioView.vue` (indicatori in alto); test accanto.

- [ ] Test: con una visita senza plicometria c'è **un solo** riquadro `data-test="misure-mancanti"`, che nomina ciò che manca e porta a modificare quella visita; niente `andamento-una-visita` né card Plicometria vuota.
- [ ] Test: massa grassa e magra senza valore non compaiono tra gli indicatori; Peso e BMI restano sempre.
- [ ] Test: con tutte le misure il riquadro non c'è; paziente archiviato: testo senza pulsante; con due visite i grafici restano come oggi.
- [ ] Implementa. Il riquadro unico raccoglie anche la frase sui grafici dalla seconda visita e la riga sulla BIA. Se resta una sola card di misure occupa tutta la larghezza.

### Task 2: filtri ed elenchi di Pazienti e Piani

**File:** `views/pazienti/PazientiListView.vue`, `views/pianiAlimentari/PianiAlimentariListView.vue` e i loro spec.

- [ ] Test, in entrambe: pulsante «Filtri» sulla riga della ricerca; con due filtri attivi «Filtri · 2»; «Nessuno attivo» non compare mai; `aria-expanded` segue il pannello.
- [ ] Implementa: via la riga separata e il divisore; il pannello si apre sotto la ricerca, uguale a oggi.
- [ ] Elenco a schede: togli bordo, fondo e margine del contenitore esterno; la tabella tiene il suo.

### Task 3: Impostazioni

**File:** `views/impostazioni/ImpostazioniView.vue`, `components/impostazioni/DueFattoriSezione.vue`, `GoogleCalendarSezione.vue`, `AspettoSezione.vue`.

- [ ] Pagina larga al massimo `max-w-4xl`, allineata a sinistra.
- [ ] Da 640 px l'azione principale di ogni riquadro sta a destra del testo; sotto, a capo come oggi. Gli stati con più contenuto (2FA attivo, Google collegato, procedure) tengono la disposizione attuale.
- [ ] I test esistenti delle tre sezioni restano verdi.

### Task 4: editor del piano e login

**File:** `views/pianiAlimentari/PianoAlimentareFormView.vue` (righe ~1455, 1546, 1625, 1812, 1851, 2015), `views/auth/LoginView.vue:131`.

- [ ] Tema scuro: aggiungi `dark:bg-transparent` ai campi con `border-0 bg-transparent` (nome del piano, nome del pasto, note). Test: ognuno ha la classe.
- [ ] Zuccheri, fibra, ferro, calcio e acqua in una riga sola di testo, senza riquadri, `data-test="micro-giorno"`; i quattro valori principali non cambiano.
- [ ] Fascia con data, obiettivo e fine piano: contenuto allineato al bordo sinistro.
- [ ] Login: campo password senza testo di esempio.

### Task 5: verifica

- [ ] `npx vue-tsc --noEmit` e `npx vitest run` puliti; giro nel browser sulle schermate toccate; anteprima di stampa anche di macronutrienti ed esempi intercambiabili; wiki (`stato.md`, `log.md`).
