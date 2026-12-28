# CSV e PDF scaricati dalla webapp BodyGram (28 dicembre 2026)

Andrea ha scaricato tre CSV (due di un solo paziente, uno di un gruppo intero) e lo stesso referto in due PDF, salvati con «Salva come PDF» e con «Microsoft Print to PDF». Analisi di Claude in locale: qui solo struttura, nessun nome né valore. I file non sono nel repo.

## CSV

- UTF-8 senza BOM, separatore `;`, a capo LF, 62 colonne con nomi in inglese, uguali nei tre file. **Una riga per esame**: il file di un paziente contiene più esami, quello del gruppo più pazienti (18 esami, 11 pazienti).
- Decimali con la virgola, migliaia col punto (`BMR`: `9.999,9`). `ExamDate` è `GG/MM/AA`: verificato con l'età, 21 righe su 21. `BirthDate` è `AAAA-MM-GG`. `Gender` è `M` per gli uomini; il codice delle donne non è noto. Alcuni nomi hanno spazi in più.
- **Compilate**: `Height`, `Weight`, `Rz`, `Xc`, `PA`, `FFM`, `FM`, `TBW`, `ECW`, `BMR`, `FM%`, `FFM%`, `TBW%`, `ECW%`, `ICW%`, `IdealWeight`, `SMM`, `aLST`, `lLST`, oltre a nome, sesso, nascita, età, data e ora.
- **Sempre `0`, cioè mancanti**: `BCM`, `BMI`, `BCMI`, `Hydration`, `Nutrition`, `NAK`, `MM`, `MM%`, `ECM`, `MQI`, `SMI`, `ASMM`, `ASMMI`, `FMI`, `FFMI`, `SPA`. Uno zero non va mai salvato come misura.
- Vuote: contatti, `PatientCode` e circonferenze.
- Controlli riusciti su 21 righe: FFM + FM = peso, angolo di fase da RZ e XC, percentuali, ECW% + ICW% = 100.
- Non ci sono intervalli di riferimento né differenze dal valore medio.

## PDF

- **«Salva come PDF» (Chrome): testo vero.** I valori confrontati (peso, altezza, angolo di fase, TBW, ECW, FFM, FM, BMR) coincidono col CSV; RZ e XC sono serviti a trovare l'esame.
- **«Microsoft Print to PDF»: nessun testo**, da rifiutare.
- BodyGram 3.5.34 (i primi due referti erano della 3.0.32). C'è l'indice nutrizionale (CHI). La tabella è diversa: ci sono intervalli per più valori, SMM, TDEE, a-LST e l-LST. **Non c'è BCM**.
- Non verificato: ellissi di questo PDF, referti di donne, file salvati dal Mac, altre configurazioni oltre a «Sport & Activity».
