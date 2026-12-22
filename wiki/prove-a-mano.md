---
title: Prove a mano — Google Calendar e accesso a due fattori
tags: [prove, google-calendar, due-fattori]
stato: in-discussione
creato: 2026-12-21
aggiornato: 2026-12-22
fonti: [../docs/superpowers/specs/2026-12-12-google-calendar-collegamento-sicuro-design.md, ../docs/superpowers/specs/2026-12-12-accesso-due-fattori-design.md]
---

# Prove a mano — Google Calendar e accesso a due fattori

Le fa Andrea nel browser, dopo l'integrazione del 2026-12-21. Segna `[x]` quando riesce; se qualcosa non torna, scrivi accanto cosa hai visto.

## Prima di iniziare

- Dal 2026-12-22 il backend applica anche la **V44** (formato degli eventi Google).
- Il backend applica la **V43** a `hexis` al primo avvio. Non cancella visite né collegamenti; annulla solo i consensi Google lasciati a metà.
- **I dettagli su Google partono ridotti.** Se il tuo profilo è già collegato, gli eventi che mostrano il nome del paziente diventano generici («Visita») entro pochi minuti. Per riavere i nomi: Impostazioni, «Mostra nome del paziente, testo dei promemoria e link del videoconsulto».
- Per il 2FA serve `DUE_FATTORI_KEY` in STS (`openssl rand -base64 32`, diversa da `GOOGLE_TOKEN_KEY`). Dopo la prima attivazione non va più tolta né cambiata: senza, il backend non parte.
- Usa l'account Google di prova.

## Google Calendar

| | Prova | Risultato atteso |
|---|---|---|
| [–] 1 | *Non applicabile: su `hexis` non c'era un account collegato.* Avvia il backend con il profilo già collegato e guarda gli eventi su Google | I titoli con il nome diventano generici, senza doppioni. In Impostazioni il collegamento risulta ancora attivo |
| [ ] 2 | Scollega, aspetta la fine, poi «Collega Google Calendar» e dai il consenso | Toast «Google Calendar collegato.»; l'indirizzo torna `/impostazioni`, senza `google=` né `#ritorno=` |
| [ ] 3 | Avvia un collegamento e, alla pagina di Google, copia l'indirizzo in una finestra in incognito. Dai lì il consenso | Il calendario non viene collegato, né lì né nel tuo profilo. Ripetendo il collegamento normale funziona |
| [ ] 4 | Crea una visita, spostala in Hexis, poi spostala su Google | Su Google compare in pochi secondi. Lo spostamento fatto su Google arriva in Hexis entro circa 2 minuti |
| [ ] 5 | Accendi e spegni «Mostra nome del paziente e note» | I titoli passano da generici a completi e viceversa; alla fine «Tutti gli eventi su Google sono aggiornati» |
| [ ] 6 | Con Google collegato, reimposta la password da «Password dimenticata» e rientra | Avviso «L'invio a Google è sospeso» in Impostazioni e in Agenda |
| [ ] 7 | Con l'invio sospeso, sposta una visita in Hexis e, **dopo**, la stessa visita su Google a un altro orario. Poi «Conferma e riattiva» | In Hexis e su Google resta l'orario messo su Google, il più recente |
| [ ] 8 | «Scollega» | «Scollegamento in corso», poi gli eventi di Hexis spariscono da Google (inizia dopo circa un minuto) |

## Accesso a due fattori

| | Prova | Risultato atteso |
|---|---|---|
| [ ] 9 | Impostazioni, «Attiva»: inquadra il QR, scrivi il codice, salva i codici di recupero | La sezione mostra «Attivo dal …» e i codici rimasti |
| [ ] 10 | Esci e rientra; prima un codice sbagliato, poi quello giusto con il dispositivo ricordato | Il codice sbagliato è rifiutato. Al rientro successivo sullo stesso browser il codice non viene chiesto |
| [ ] 11 | «Dimentica tutti i dispositivi», esci e rientra | Il codice viene chiesto di nuovo |
| [ ] 12 | Esci e rientra con un codice di recupero, poi riprova con lo stesso | La prima volta entra e i codici rimasti calano di uno; la seconda è rifiutato |
| [ ] 13 | «Rigenera i codici di recupero» | Codici nuovi; uno di quelli vecchi non funziona più |
| [ ] 14 | Con 2FA attivo e Google collegato, reimposta la password | Al rientro il codice è chiesto anche sui dispositivi ricordati, e Google risulta sospeso |
| [ ] 15 | «Disattiva» con password e codice | Si rientra con la sola password |

## Secondo fattore obbligatorio

Riavvia il backend con `DUE_FATTORI_OBBLIGATORIO=true`; alla fine toglilo.

| | Prova | Risultato atteso |
|---|---|---|
| [ ] 16 | Entra con il 2FA disattivato | Si arriva alla pagina «Attiva l'accesso a due fattori» e il resto dell'app non si apre finché non è attivo |
| [ ] 17 | Apri Hexis anche in un secondo browser. Nel primo, Impostazioni, «Riconfigura» con password e codice di recupero | Il primo passa subito alla nuova configurazione con un QR nuovo; il secondo deve rifare l'accesso |
| [ ] 18 | Completa la configurazione | Vale solo la nuova voce nell'app di autenticazione; i vecchi codici di recupero sono rifiutati |

## Formato nuovo degli eventi Google (V44, 2026-12-22)

Mai provato con Google vero.

| | Prova | Risultato atteso |
|---|---|---|
| [ ] 19 | Con i dettagli completi, crea una visita, un videoconsulto con link, un promemoria con orario e un'indisponibilità | Titoli con nome o testo, colori verde, blu, giallo e grigio; il link del videoconsulto è nel luogo e si apre dal telefono; il promemoria risulta «disponibile» |
| [ ] 20 | Passa ai dettagli ridotti | Nomi, testi e luogo spariscono, anche da un videoconsulto già passato |
| [ ] 21 | Con eventi inviati prima della V44, avvia il backend e aspetta qualche minuto | Gli eventi da oggi in avanti prendono colori e titoli nuovi; quelli passati restano com'erano |
| [ ] 22 | Prima di avviare con la V44, cancella a mano su Google un evento futuro | Non ricompare su Google; in Hexis la visita risulta annullata |
