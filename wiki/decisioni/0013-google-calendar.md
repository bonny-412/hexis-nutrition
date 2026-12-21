---
title: 0013 - Google Calendar
tags: [adr, agenda, google-calendar, oauth]
stato: stabile
creato: 2026-12-10
aggiornato: 2026-12-21
fonti: [../../docs/superpowers/specs/2026-12-10-google-calendar-design.md, ../sorgenti/2026-11-26-richieste-di-edoardo.md]
---

# ADR 0013 — Google Calendar

## Contesto

Terza richiesta di Edoardo, l'amico che finanzia Hexis ([richieste](../sorgenti/2026-11-26-richieste-di-edoardo.md)): vedere gli appuntamenti di Hexis sul proprio Google Calendar, da telefono e computer, e poterli spostare o cancellare anche da lì. L'agenda deve restare **sempre allineata**, non un "aggiungi a Google" fatto a mano. Design completo: [spec](../../docs/superpowers/specs/2026-12-10-google-calendar-design.md). Come funziona oggi: [moduli/google-calendar](../moduli/google-calendar.md).

## Decisione

- **Collegamento OAuth** con l'API Google Calendar, per professionista, da una nuova pagina Impostazioni. Funziona su `localhost`, senza dominio.
- **Calendario principale** del professionista, permesso `calendar.events`. **Scelta di Andrea**, contro la proposta iniziale di Claude (un calendario "Hexis" dedicato).
- **Da Hexis verso Google con "da allineare" + job**: ogni modifica dell'agenda segna una riga di `google_eventi` nella **stessa transazione** del salvataggio; un job ogni 5 secondi manda a Google lo stato attuale (crea, aggiorna, cancella), con nuovi tentativi.
- **Da Google verso Hexis**: lettura incrementale (`events.list` con `syncToken`) ogni 2 minuti, **solo per gli eventi nati in Hexis** (spostamento e cancellazione). Titolo, descrizione e invitati modificati su Google si ignorano.
- **Nel titolo il nome completo** del paziente, nessun dato clinico. Le visite annullate si cancellano da Google.
  - *Nota del 2026-12-21: superato.* Dal collegamento sicuro il predefinito è **ridotto** (titoli generici, nessun nome, descrizione con il solo link a Hexis, `visibility: private`); il nome completo c'è solo se il professionista sceglie i dettagli completi. Anche il collegamento passa a due tempi con conferma autenticata e l'identità dell'account si riconosce dal `sub`, non dall'email. Vedi la [spec](../../docs/superpowers/specs/2026-12-12-google-calendar-collegamento-sicuro-design.md) e [moduli/google-calendar](../moduli/google-calendar.md#collegamento-in-due-tempi-dal-2026-12-21).
- **Modifiche da Google che violano le regole di Hexis** (fuori 07:00–20:00, visita su due giorni, blocco oltre 62 giorni, ...) sono rifiutate: l'evento su Google viene rimesso com'era e il professionista vede un avviso in Agenda.

## Alternative considerate

- **Calendario "Hexis" dedicato**: separazione netta, consenso più ristretto, scollegamento pulito anche se l'accesso viene revocato da Google. Scartato da Andrea: il professionista li vuole nel suo calendario; se revoca l'accesso da Google invece di scollegare da Hexis, gli eventi restano lì ed è una sua scelta.
- **Chiamata diretta a Google durante il salvataggio**: la più semplice, ma il salvataggio aspetta Google e, se Google non risponde o il backend si riavvia, la modifica si perde in silenzio. Scartata.
- **Evento interno dopo il commit, inviato in modo asincrono** (`@TransactionalEventListener` + `@Async`): un riavvio o un errore perde la modifica; aggiungere i nuovi tentativi significa rifare l'approccio "da allineare". Scartata.
- **Feed iCal in abbonamento** (5–8 h): nessuna verifica di Google, ma Google lo rilegge ogni 8–24 ore, non si può modificare da Google e richiede Hexis online. Scartato: l'obiettivo è l'allineamento quasi immediato in entrambe le direzioni.
- **Avviso push di Google** (canale di notifica, per il ritorno immediato): richiede Hexis online su un dominio verificato. **Rimandato** a dopo la messa online, se i 2–3 minuti della lettura periodica danno fastidio.

## Motivazioni

- Nessuna modifica si perde e il salvataggio non dipende da Google (anti-obiettivi della spec): la riga "da allineare" sopravvive a riavvii e a Google giù, e la stessa tabella serve al ritorno e allo scollegamento.
- Il polling incrementale è l'unica strada per il ritorno prima della messa online.
- L'identificativo nascosto sull'evento (`hexisAppuntamentoId`) **da solo non basta** per applicare una modifica: si verifica sempre la riga di `google_eventi` dello stesso professionista, perché l'utente può modificarlo su Google.

## Conseguenze

- Quattro nuove tabelle (migrazione V39, vedi [modello-dati](../modello-dati.md#google-calendar-v39-e-v40-2026-12-10)) e sei endpoint ([api-contracts](../api-contracts.md#google-calendar-dal-2026-12-10)).
- **Il nome del paziente compare su Google**, fuori da Hexis: è un dato sanitario. La schermata di collegamento lo dichiara; va scritto nell'informativa privacy.
- **App non verificata**: per il primo rilascio l'app Google resta "In production" non verificata (avviso "app non verificata", massimo 100 utenti). La verifica servirà vendendo ad altri professionisti e richiede dominio, home page e informativa privacy.
- Il ritorno ha un ritardo fino a 2–3 minuti; in caso di modifica contemporanea su entrambi i lati vince la più recente.
- Funzione **spenta** senza `GOOGLE_CLIENT_ID`: la sezione in Impostazioni non compare e i job non fanno nulla (come le push senza chiavi VAPID).
- Scritto **senza test nuovi** (decide Andrea) e **non provato con Google vero**: servono le credenziali OAuth di Andrea ([stato](../stato.md#prossimo-passo-consigliato)).
