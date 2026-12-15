---
title: 0014 - Accesso a due fattori
tags: [adr, auth, due-fattori, totp, sicurezza]
stato: stabile
creato: 2026-12-14
aggiornato: 2026-12-14
fonti: [../../docs/superpowers/specs/2026-12-12-accesso-due-fattori-design.md, ../sorgenti/2026-11-28-accesso-due-fattori.md]
---

# ADR 0014 — Accesso a due fattori

## Contesto

Hexis contiene i dati sanitari dei pazienti di uno studio: chi ruba o indovina la password di un professionista vede tutto. Prima della messa online dell'area professionista ([0012](0012-primo-rilascio-solo-area-professionista.md)) si aggiunge un secondo fattore all'accesso; è anche un argomento di vendita. Richiesta di Andrea del 28/11 ([sorgente](../sorgenti/2026-11-28-accesso-due-fattori.md)), design completo nella [spec](../../docs/superpowers/specs/2026-12-12-accesso-due-fattori-design.md). Come funziona oggi: [moduli/accesso-due-fattori](../moduli/accesso-due-fattori.md).

## Decisione

- **App di autenticazione (TOTP a 6 cifre)**, gestita da Impostazioni, solo per i professionisti.
- **10 codici di recupero** monouso, da 16 caratteri (80 bit), conservati come impronta SHA-256.
- **Facoltativo al lancio**, con avviso in Dashboard e interruttore `DUE_FATTORI_OBBLIGATORIO` per renderlo obbligatorio (`403 DUE_FATTORI_DA_CONFIGURARE`, rotte di configurazione escluse).
- **"Ricorda questo dispositivo" per 30 giorni**, solo con un TOTP, mai con un codice di recupero.
- **Login in due passi con sfida salvata nel database**: monouso, 5 minuti, legata alla `versione_sessione`, al massimo 5 codici sbagliati.
- **Limiti ai tentativi per email normalizzata**, anche inesistente: 10 password sbagliate → 15 minuti; 5 codici sbagliati → blocchi crescenti 15 minuti, 1 ora, 24 ore.
- **Concorrenza**: ogni verifica è una transazione con lock sulla riga del professionista e su quella dei tentativi, e consumo con aggiornamenti condizionati. Un passo TOTP vale una volta sola per professionista (`ultimo_passo_totp`).
- **Cifratura del segreto** con `DUE_FATTORI_KEY` (AES-256-GCM, AAD legato all'id del professionista e alla colonna), chiave **distinta** da `GOOGLE_TOKEN_KEY`; componente comune `CifraturaAesGcm`, compatibile con i token Google già salvati.
- **Avvio rifiutato** se la chiave manca quando serve, è malformata, coincide con quella Google o non corrisponde ai segreti salvati (valore di controllo in `verifiche_chiavi`). Mai accesso con la sola password a chi ha il secondo fattore.
- **L'attivazione chiude le altre sessioni** (incrementa `versione_sessione`) e restituisce un JWT nuovo alla sessione in uso. Il reset della password non salta il secondo fattore e dimentica i dispositivi.
- **Recupero manuale** con `hexis_recupero_due_fattori(...)` dopo verifica su un recapito già noto, tracciato in `interventi_sicurezza`; **rotazione** della chiave con `hexis_azzera_due_fattori_tutti(...)`.

## Alternative considerate

- **Token intermedio firmato** al posto della sfida: non si annulla dopo l'uso e non si lega alla versione di sessione senza leggere comunque il database. Scartato.
- **Tutto in una richiesta** (password e codice insieme): la password resta nella pagina del codice e viaggia due volte. Scartato.
- **SMS o codice via email**, passkey: fuori ambito ora.
- **Codici di recupero da 10 caratteri (50 bit)**: con un database rubato e SHA-256 dieci codici per account si trovano in poche ore su una GPU. Con 80 bit no.
- **Blocchi fissi di 15 minuti sul codice**: con tre codici validi per tentativo chi conosce la password ha circa una probabilità su 700 al giorno di indovinare; con i blocchi crescenti scende sotto una su 60.000.
- **Ricordare il dispositivo anche con un codice di recupero**: chi lo usa ha probabilmente perso il telefono, e chi l'ha rubato non deve guadagnare 30 giorni di accesso.
- **Ricifratura automatica alla rotazione**: costo e rischio non giustificati per una procedura rara; si azzera e si riattiva.
- **Contatori solo in lettura-poi-aggiornamento senza lock**: richieste parallele superano il limite o consumano due volte lo stesso codice.

## Motivazioni

- Anti-obiettivi della spec: un blocco che rivela quali email esistono, un professionista chiuso fuori senza via d'uscita, **un codice che vale due volte**, un accesso con la sola password quando il secondo fattore è attivo, la perdita dei dati non salvati di una pagina (la finestra di sessione scaduta e quella dell'obbligo non navigano).
- Il recupero richiede un canale già noto perché è l'unico punto in cui un attaccante può convincere una persona invece di battere un codice.

## Conseguenze

**Accettate in revisione (scarti dalla spec o scelte lasciate al codice):**

- **Password o codice sbagliati su rotte con sessione valida rispondono `422`**, non `401`: il client legge ogni `401` come sessione scaduta.
- **`410`** per attivazione scaduta o 5° codice sbagliato in conferma; **`429` anche al 5° codice sbagliato** (non solo dopo); sfida non più valida = `401` con `codice: SFIDA_SCADUTA`; chiave illegibile a runtime = `409` senza contare un errore.
- **La disattivazione non incrementa `versione_sessione`**: le altre sessioni restano aperte (la spec chiude le sessioni solo per l'attivazione). Dispositivi, sfide e codici sì, si cancellano.
- **Riconfigura con l'obbligo** (15/12/2026, Andrea, scostamento dalla spec §14 che nascondeva "Disattiva"): con `DUE_FATTORI_OBBLIGATORIO=true` la disattivazione è permessa con password e codice (di solito di recupero), si presenta come "Riconfigura", chiude tutte le altre sessioni e restituisce un token nuovo; l'obbligo resta perché subito dopo vale il `403`. Senza, chi perde il telefono restava senza via d'uscita se non il recupero manuale.
- `/auth/me` aggiunge anche `dueFattoriDisponibile` (funzione accesa dalla chiave) e `dueFattoriAttivoDal`, oltre ai tre campi della spec.
- Il recupero manuale e la rotazione sono **funzioni SQL nella migrazione V42**, non uno script in `backend/scripts/`; `hexis_azzera_due_fattori_professionista` resta pubblica, senza `REVOKE`.
- I tre punti di §18 della spec (blocchi crescenti, niente "ricorda" con un codice di recupero, codici da 80 bit) sono implementati come scritti, con il "perimetro completo" confermato da Andrea il 12/12/2026; da ricontrollare da lui nel riepilogo finale.
- Funzione spenta senza chiave: la sezione sparisce. Con `DUE_FATTORI_OBBLIGATORIO=true` la chiave è necessaria per avviare.

**Non fatto:** email di avviso su attivazione e disattivazione, conteggio per IP, secondo fattore per i pazienti, qualunque modifica a Google Calendar.
