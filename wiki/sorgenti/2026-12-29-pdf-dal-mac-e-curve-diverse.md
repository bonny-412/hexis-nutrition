# PDF di Edoardo dal Mac: niente testo e curve diverse (29 dicembre 2026)

Andrea: «questo è il pdf che Edoardo ha scaricato usando safari dal suo mac». Analisi di Claude in locale; qui nessun nome né valore del paziente, e il file non è nel repo.

## Il file

- «Composizione corporea riassuntiva», un uomo, una pagina. Le proprietà dicono creato da «Bodygram Desktop» con macOS 27.0.1, non da Safari.
- **Il testo non si estrae**: solo due cifre del grafico sono testo, il resto è disegnato. È leggibile a occhio, non da Hexis con una lettura semplice.
- In tabella ci sono massa muscolo-scheletrica, dispendio totale (TDEE) e intervalli di riferimento per più valori. Non c'è la massa cellulare.
- Il grafico mostra due punti, con i numeri 2 e 3.

## Le curve non sono le stesse degli altri referti

Tutti uomini, tutti con titolo «Biavector® Sport & Activity». Misurate sui tracciati, stesso metodo per entrambi i file.

| | mx | sx | my | sy | r |
|---|---|---|---|---|---|
| Referto dal Mac | 298,8 | 41,2 | 30,8 | 7,2 | 0,38 |
| Uno dei due referti del 28/12, rimisurato | 253,4 | 30,1 | 33,8 | 4,9 | 0,56 |

- Il centro del referto dal Mac è quello che la prima versione del progetto BIA dava per la popolazione generale (298,6 e 30,8, attribuito a memoria a Piccoli e altri, 1995). Larghezza e inclinazione sono vicine ma non uguali (43,2 e 0,47).
- **Non sappiamo che cosa le fa cambiare**: forse un'impostazione del paziente, del gruppo o di BodyGram. Il CSV di questo paziente non c'è, quindi non si sa se il CSV lo dice. `Configuration` potrebbe non bastare, perché il titolo del grafico è lo stesso.

## Manuali Akern sul CSV (cercati online, letti solo gli estratti)

Il CSV di un paziente contiene tutti i suoi esami, quello di un gruppo tutti gli esami dei suoi pazienti ([Bodygram PLUS](https://www.akern.com/images/documents/Manuale_Bodygram_plus_REV.3_Giugno_2014.pdf)). Riguardano il vecchio programma per Windows, non la webapp.
