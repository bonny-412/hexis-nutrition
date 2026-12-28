# Il referto che usa Edoardo (28 dicembre 2026)

Andrea: «Edoardo mi ha detto "Composizione corporea riassuntiva"». È il tipo dei [due referti](2026-12-28-due-referti-bodygram.md) il cui testo non si estrae.

## Prova di lettura (Claude, sui due file, in locale; nessun dato salvato)

- **Si può leggere lo stesso, senza OCR**, riconoscendo la forma delle lettere. I due file usano le stesse forme vettoriali: 104 su 104. I codici invece cambiano da un file all'altro, quindi la chiave è la forma.
- **Tabella e testi**: con una tabella forma → lettera si decifra tutto, nessun carattere sconosciuto nei due file.
- **Valori in testata** (peso, altezza, RZ, XC, idratazione, BMI): sono tracciati unici, ogni cifra ripetuta tre volte per fare il grassetto. Le cifre imparate dal primo file leggono il secondo.
- **Controlli riusciti in entrambi**: ECW + ICW = TBW; FFM + FM = peso; percentuali; BMI; angolo di fase = arcotangente di XC/RZ.
- **Idratazione**: non è sempre TBW/FFM dei valori stampati (in un file differisce di 2,1 punti). Il controllo previsto nel progetto non vale per questo referto.
- Percentuali: TBW, FFM e FM sul peso; ECW e ICW sulla TBW; BCM sulla FFM.

## Limiti

- Provato solo su due file, stesso programma (PDFCreator) e stessa versione (BodyGram 3.0.32).
- Edoardo usa un Mac e PDFCreator, per quanto ne sa Claude, è per Windows: un PDF salvato dal Mac può essere fatto in un altro modo. Serve un file dal computer che userà davvero.
