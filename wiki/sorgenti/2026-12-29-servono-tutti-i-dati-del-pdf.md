# A Edoardo servono tutti i dati del PDF (29 dicembre 2026)

Andrea: «Fermiamoci un attimo, perchè a Edoardo servono tutti i dati mostrati dal pdf. Per esempio l'idratazione è importante».

## Verifica di Claude, in locale, sui file già ricevuti

- **CSV**: mancano idratazione, indice nutrizionale (CHI), TDEE, valori di riferimento, differenze dal valore medio. L'idratazione non si può ricavare: TBW/FFM coincide con quella stampata in un referto su tre (negli altri differisce di 0,3 e 2,1 punti).
- **PDF della webapp salvato da Chrome** (Windows, BodyGram 3.5.34): testo vero, con **tutti** i dati, compresi idratazione, CHI, SMM, TDEE, a-LST, l-LST, riferimenti e differenze.
- **PDF dell'app «Bodygram Desktop» sul Mac**: lettere come disegni. Le forme si ripetono (209 diverse su 1443), quindi si potrebbero riconoscere, ma è più lavoro ed è più fragile: può smettere di funzionare a un aggiornamento dell'app.
- **I riferimenti cambiano da un paziente all'altro**, come le ellissi: angolo di fase 6,0-7,7 in un referto e 6,5-8,1 in un altro, due uomini di 19 e 21 anni. Vanno letti da ogni referto, non scritti in Hexis.
- Le ellissi sono tracciati in tutti i PDF misurati finora: in teoria si possono leggere anche quelle dal referto. Non provato con la libreria che userebbe Hexis.

## Non verificato

PDF salvato dal Mac aprendo BodyGram nel browser (Safari o Chrome).
