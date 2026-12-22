# Inventario delle funzioni: oggi e nel bozzetto

> Copia del 22 dicembre 2026. Le immagini citate e la galleria oggi/dopo (`galleria.html`) stanno in `.superpowers/giro-design/`, solo sul PC di Andrea e ignorate da Git (81 MB). Dove i due passaggi si contraddicono vale il secondo: barra scura, stesse funzioni di oggi. La direzione **non è ancora approvata**.

Serve a verificare il vincolo «le funzioni devono rimanere le stesse». Ogni riga è una funzione o un dato di oggi, con il posto che ha nel bozzetto. «=» vuol dire stesso posto, stesso comando e stesso numero di passaggi.

**Come è stato controllato**

1. I bozzetti sono la pagina vera dell'app con l'aspetto nuovo, non un disegno: pulsanti, menu, campi e dati sono quelli in funzione.
2. Per 71 schermate e stati (70 a 375 px), a 1440, 768 e 375 px, uno script ha elencato tutti i comandi e tutti i testi visibili oggi e nel bozzetto e li ha confrontati. **Nessun comando manca, a nessuna misura.** Le differenze nei testi sono tutte spiegate in fondo.
3. Poi il riscontro a occhio sulle foto. Ha trovato un errore che lo script non vede: le variazioni «vs prec.» avevano perso il verde e il rosso. Corretto (`v2-paziente-03-1440.png`).

## In tutte le pagine

| Oggi | Nel bozzetto |
|---|---|
| Barra: Dashboard, Agenda (con segnale di novità), Pazienti, Piani alimentari, Alimenti, Comprimi | = |
| Ricerca con Ctrl+K: azioni e pazienti | Header, sempre visibile; sotto 1024 px icona, come oggi |
| Campanello: notifiche lette e da leggere, segnale sul pulsante | Header, sempre visibile |
| Menu profilo: nome, email, Impostazioni, Esci | Header da 1024 px; sotto, nel menu laterale, come oggi |
| Menu laterale a scomparsa sotto 1024 px | =, primo pulsante dell'header |
| Titolo e sottotitolo della pagina | Nell'header; a 375 il sottotitolo sta sotto |
| Link «Torna a…» | Nell'header, a sinistra. A 375 il testo è abbreviato («Pazienti»), l'etichetta per i lettori di schermo resta intera |

## Accesso

| Oggi | Nel bozzetto |
|---|---|
| Login: email, password, mostra password, «Password dimenticata?», «Ricordami», Accedi | = |
| Password dimenticata: email, invio, Torna al login | = |
| Nuova password: due campi, mostra password, conferma, Torna al login | = |
| Secondo fattore: codice, «Ricorda per 30 giorni», Conferma, codice di recupero, Torna alla password | = |
| 404: Torna alla dashboard | = |

## Dashboard

| Oggi | Nel bozzetto |
|---|---|
| Saluto e data | Header; a 375 la data è sopra la fascia |
| «Oggi ti restano 3 visite su 4», prossima visita con ora e nome | Titolo della fascia |
| Apri l'agenda; Nuovo (con il suo menu) | = nella fascia |
| Avviso sui due fattori: Attiva in Impostazioni, chiudi | = sotto la fascia |
| Settimana: sette giorni cliccabili, pallini per tipo, conteggi, festività | = |
| Prossimi impegni: ora, nome, obiettivo, ultima visita, stato del piano, nota, videoconsulto, apertura del dettaglio, Vedi l'agenda | = |
| **Avvia visita su tutte le visite di oggi** | = su tutte: pieno sulla prossima, con bordo sulle altre |
| Pazienti attivi; Visite lun-dom | = |
| Da fare: Scadenze e Bozze con i conteggi, Duplica piano e apertura delle bozze | = |
| Pazienti da richiamare | = |
| Stati vuoti | = (`v2-dashboard-vuota`) |
| *Aggiunta rifiutabile* | Linea della giornata, sotto la frase |

## Agenda e impegni

| Oggi | Nel bozzetto |
|---|---|
| Precedente, Oggi, successivo, periodo; Giorno, Settimana, Mese; Filtra; Nuovo (tre tipi) | = |
| Ora corrente, festività, fine settimana, spazi liberi cliccabili, trascinamento | = (trascinamento non toccato e non provato) |
| Impegni con tipo, stato, menu «…»; «altri N» e giorno cliccabile nel mese | = |
| Dettaglio: tipo, nome, data, ora, durata, nota, link, stato; Avvia visita o Segna come fatto, Modifica, Altro | = per visita, videoconsulto, annullata, conclusa, promemoria, indisponibilità |
| Conferme di annullamento ed eliminazione | = |
| Nuovo appuntamento, promemoria, indisponibilità: tutti i campi, notifica e anticipo | = |

## Pazienti

| Oggi | Nel bozzetto |
|---|---|
| Ricerca; Filtri (obiettivo, ultima visita da/a, prossima visita, archiviati, Pulisci) | = |
| Tabella o Schede; nelle schede, ordinamento e verso | =, sulla stessa riga della ricerca invece che su tre righe |
| Nuovo paziente | Stessa riga, a destra |
| Colonne: nome, **email**, obiettivo e da quando, ultima visita, prossima visita, piano e scadenza | = |
| Ordinamento su paziente, ultima visita, piano | = |
| **Icona cartella**, menu «…» con tutte le voci | = |
| Conteggio e pagine; nessun risultato; elenco vuoto | = |
| *Aggiunta rifiutabile* | Colonna del tempo, tra prossima visita e piano, solo da 1024 px |

A 768 le iniziali nel cerchio spariscono dalla tabella per far entrare le azioni, che oggi escono dallo schermo. È decorazione, il nome resta.

## Nuovo paziente

Tutti i campi anagrafici, età calcolata, contatori, dati della visita, BIA, plicometria, circonferenze, Annulla e Salva: =.

## Scheda paziente

| Oggi | Nel bozzetto |
|---|---|
| Torna alla lista pazienti | Header |
| Iniziali, nome, **matita anagrafica** | Fascia |
| Email cliccabile, obiettivo attuale, «paziente dal» | Fascia, senza i puntini di separazione; a 375 le stesse voci di oggi |
| **Prossima visita: 28 dic 2026 · 11:00**, cliccabile; «Nessuna visita programmata» | Fascia |
| Stato account e **Invita** (oggi spento con `AREA_PAZIENTE_ATTIVA`) | Fascia, accanto alla prossima visita (`v2-paziente-account`) |
| Nuovo piano, Nuovo appuntamento, Nuova visita (a 375 le prime due nel menu «…») | Fascia |
| Peso, **BMI, massa grassa, massa magra**, con variazione e giudizio verde/rosso | Fascia; il giudizio è una targhetta chiara, perché verde e rosso sul petrolio non si leggono |
| Panoramica: grafico del peso | Nella fascia, solo in Panoramica |
| Panoramica: BMI, Composizione, Plicometria, Circonferenze, nota BIA | = |
| **Profilo completo**, Modifica, dati non indicati, storia, terapie, Aggiungi | = |
| Storico: riga per visita, espansione, tutti i valori, nota, Modifica, Elimina con conferma, Carica altre | = |
| Confronto: scelta visita A e B, tutti i parametri e la variazione | =; a 375 la tabella entra per intero |
| Piani: piano attivo, Duplica, Apri, durata, piani precedenti con apertura | =; a 375 «Apri piano» torna visibile |
| Paziente senza visite: Registra la prima visita | = |
| *Aggiunta rifiutabile* | Piani sotto la curva; clic sugli indicatori per cambiare misura |

## Visita

| Oggi | Nel bozzetto |
|---|---|
| Obiettivo, data, altezza, peso, BMI calcolato, note con contatore | Una riga sola a 1440, poi le note |
| BIA (file CSV e avviso), plicometria (protocollo, pliche, tripla misurazione), circonferenze (dominante, non dominante) | = |
| Riepilogo precedente | = |
| **Barra Annulla / Salva**, «Modifiche non salvate», conferma di uscita | = |
| Scelta del paziente; Modifica visita | = |

## Piani ed editor

| Oggi | Nel bozzetto |
|---|---|
| Elenco: ricerca, Filtri (quattro date, Pulisci), stati, Tabella o Schede, ordinamenti, Nuovo piano, cartella, «…» | =, su una riga; nelle schede a 1440 «Nuovo piano» va su una seconda riga |
| Editor: paziente, nome e matita, stato, ultima visita, Note con numero, «…», tre modalità | = |
| Data di partenza, obiettivo con «i», fine piano | = |
| Giorni con kcal | A 1440 colonna, a 768 riga di sette, a 375 menu come oggi |
| Energia, macro, totali dei micronutrienti | = |
| Pasti: nome, kcal, «…», quantità, sostituisci, rimuovi, aggiungi, nota | = |
| **Micronutrienti per alimento** | A 1440 in riga; a 768 sotto l'alimento, ognuno con il suo nome; a 375 come oggi |
| Macronutrienti: target del giorno, Applica a tutti i giorni, nota, controllo sulle kcal | = |
| Esempi: categorie, conteggio, esempi con nome, «…», alimenti, nota, totali, Nuovo esempio | =; «Nuovo esempio» è più basso e i nomi vanno a capo |
| Piano concluso in sola lettura, Vedi note | = |
| Note, ricerca alimento, sostituzione, cambio di modalità, opzioni | = |
| Salvataggio automatico e Chiudi | = |

## Alimenti e Impostazioni

| Oggi | Nel bozzetto |
|---|---|
| Alimenti: ricerca, Tutti / BDA / Personalizzati, ordinamento, valori, «…», Nuovo alimento, pagine | = |
| Nuovo alimento: tutti i campi | = |
| Impostazioni: due fattori, Aspetto (tre scelte) | = |

## Differenze nei testi trovate dallo script

- Puntini «·» tra i dati del paziente: tolti.
- «Peso (kg)» e «Ultime 5 visite» del grafico del peso: ora nella nota della fascia.
- Alcune date intermedie sotto i grafici: tolte dove oggi si sovrappongono. I valori e la data restano nello Storico.
- Intestazioni dei micronutrienti a 768: ora sono accanto a ogni valore.
- Iniziali a 768 in Pazienti e Piani: vedi sopra.
- A 375, la parola «Hexis» accanto al logo e i testi lunghi di «Torna a…».

## Senza un posto o non verificabili

- **Nessuna funzione vista è rimasta senza posto.**
- Google Calendar in Impostazioni e attivazione dei due fattori con i codici: non compaiono nell'ambiente di prova o non sono state aperte. Mancano sia la foto di oggi sia il bozzetto.
- Pazienti archiviati, sessione scaduta, errori di connessione, stampa: come sopra.
