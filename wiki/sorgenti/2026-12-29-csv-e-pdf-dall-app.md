# CSV e PDF dall'app «Bodygram Desktop» per Windows (29 dicembre 2026)

Andrea: «a Edoardo se i dati della tabella del pdf ci sono tutti va bene il csv». Poi ha installato l'app per Windows e salvato CSV e PDF di un paziente di cui avevamo già i file della webapp. Analisi di Claude in locale; file non nel repo.

- **CSV dell'app = CSV della webapp, identico byte per byte.** Stesse 62 colonne; idratazione e indice nutrizionale a `0` anche qui. Verificato su Windows, non sul Mac.
- **Dati della tabella che mancano nel CSV**: TDEE, valori di riferimento, differenza dal valore medio. Fuori dalla tabella mancano idratazione e indice nutrizionale (CHI).
- **TDEE**: vale metabolismo basale × 1,70 in tutti e due i pazienti controllati. Il fattore dipende probabilmente dal livello di attività scelto in BodyGram: non nel CSV.
- **Differenza dal valore medio**: in un referto è il valore meno il centro dell'intervallo (6 righe su 6), nell'altro no (1 su 6 esatta). Non ricavabile in modo sicuro, e comunque servono i riferimenti.
- **PDF**: fatto con «Microsoft Print to PDF», quindi senza testo. Non dice se l'app sappia produrre un PDF leggibile.
- **Le ellissi dipendono dal paziente, non dal programma**: con la stessa versione 3.5.3 questo paziente ha le curve di sempre, quello [stampato dal Mac](2026-12-29-pdf-dal-mac-e-curve-diverse.md) ne ha altre. Cambiano anche gli intervalli, e a quel referto mancano le righe a-LST e l-LST. Quale impostazione lo decide non è noto.
