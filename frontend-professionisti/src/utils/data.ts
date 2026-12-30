/**
 * Converte una data ISO `YYYY-MM-DD` nel timestamp (ms) della mezzanotte UTC
 * di quel giorno. Per una stringa data-only lo spec ECMAScript impone il
 * parsing come UTC, quindi il valore è indipendente dal fuso dell'utente:
 * usalo solo come coordinata numerica (es. asse x di un grafico), mai per
 * derivarne testo con i getter locali di `Date`.
 */
export function isoATimestamp(dataIso: string): number {
    return new Date(dataIso).getTime()
}

/**
 * Converte un timestamp (ms) nella data ISO `YYYY-MM-DD` del giorno UTC
 * corrispondente. Usa solo getter UTC: i getter locali applicherebbero
 * l'offset del fuso del browser, spostando la data al giorno sbagliato.
 */
export function timestampAIso(timestamp: number): string {
    const d = new Date(timestamp)
    const anno = String(d.getUTCFullYear()).padStart(4, '0')
    const mese = String(d.getUTCMonth() + 1).padStart(2, '0')
    const giorno = String(d.getUTCDate()).padStart(2, '0')
    return `${anno}-${mese}-${giorno}`
}

/**
 * Formatta una data come `GG/MM/AA` per la visualizzazione.
 *
 * Accetta una data ISO `YYYY-MM-DD` (formattata per pura manipolazione di
 * stringhe) oppure un timestamp in millisecondi (normalizzato al giorno UTC).
 * Non usa mai `toLocaleDateString`, `Intl.DateTimeFormat` senza `timeZone`
 * o getter locali di `Date`: applicherebbero l'offset del fuso dell'utente
 * e potrebbero mostrare il giorno di calendario sbagliato.
 */
export function formattaDataItaliana(data: string | number): string {
    const iso = typeof data === 'number' ? timestampAIso(data) : data
    const [anno, mese, giorno] = iso.split('-')
    return `${giorno}/${mese}/${anno.slice(2)}`
}

/**
 * Formatta una data ISO `YYYY-MM-DD` come `GG/MM/AAAA` (anno completo) per
 * la visualizzazione — a differenza di `formattaDataItaliana` (pensata per
 * le etichette compatte dei grafici, anno a 2 cifre). Pura manipolazione di
 * stringhe, nessun uso di `Date`: evita lo stesso bug di fuso orario.
 */
export function formattaDataItalianaEstesa(dataIso: string): string {
    const [anno, mese, giorno] = dataIso.split('-')
    return `${giorno}/${mese}/${anno}`
}

/** "lunedì 21 dicembre" da una data ISO, con componenti locali (mai `new Date('YYYY-MM-DD')`, che è UTC). */
export function giornoPerEsteso(dataIso: string): string {
    const [anno, mese, giorno] = dataIso.split('-').map(Number)
    return new Date(anno!, mese! - 1, giorno!).toLocaleDateString('it-IT', { weekday: 'long', day: 'numeric', month: 'long' })
}

const MESI_BREVI_ITALIANI = ['gen', 'feb', 'mar', 'apr', 'mag', 'giu', 'lug', 'ago', 'set', 'ott', 'nov', 'dic']

/**
 * Formatta una data ISO `YYYY-MM-DD` come `GG mmm AAAA` (es. "01 ago 2026"),
 * con il mese abbreviato a 3 lettere in italiano. Pura manipolazione di
 * stringhe, nessun uso di `Date`: evita lo stesso bug di fuso orario.
 */
export function formattaDataItalianaConMese(dataIso: string): string {
    const [anno, mese, giorno] = dataIso.split('-')
    const nomeMese = MESI_BREVI_ITALIANI[Number(mese) - 1]
    return `${giorno} ${nomeMese} ${anno}`
}

const MESI_ITALIANI = ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno', 'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre']

/** «14 dicembre 2026» da una data ISO, senza `Date` per lo stesso motivo di sopra. */
export function dataPerEsteso(dataIso: string): string {
    const [anno, mese, giorno] = dataIso.split('-')
    return `${Number(giorno)} ${MESI_ITALIANI[Number(mese) - 1]} ${anno}`
}

/** «dal 12 lug 2026» ma «dall'11 lug 2026», «dell'8 ago»: la preposizione dipende da come si legge il giorno. */
export function conArticolo(preposizione: 'il' | 'dal' | 'Dal' | 'al' | 'del', data: string): string {
    return /^(8|11) /.test(data) ? `${preposizione === 'il' ? '' : preposizione}l'${data}` : `${preposizione} ${data}`
}

export function calcolaEta(dataNascita: string): number | null {
    if (!dataNascita) return null

    const nascita = new Date(dataNascita)
    if (Number.isNaN(nascita.getTime())) return null

    const oggi = new Date()
    if (nascita > oggi) return null

    let eta = oggi.getFullYear() - nascita.getFullYear()
    const compleannoNonAncoraArrivato =
        oggi.getMonth() < nascita.getMonth() ||
        (oggi.getMonth() === nascita.getMonth() && oggi.getDate() < nascita.getDate())

    if (compleannoNonAncoraArrivato) eta--

    return eta
}

/**
 * Etichetta corta per l'asse dei grafici: "8 set", oppure "8 set 25" se `conAnno`.
 * Accetta una data ISO o un timestamp a mezzanotte UTC; niente `Date` locale, stesso motivo di sopra.
 */
export function formattaDataBreve(data: string | number, conAnno = false): string {
    const iso = typeof data === 'number' ? timestampAIso(data) : data
    const [anno, mese, giorno] = iso.split('-')
    const testo = `${Number(giorno)} ${MESI_BREVI_ITALIANI[Number(mese) - 1]}`
    return conAnno ? `${testo} ${anno.slice(2)}` : testo
}

/**
 * Frase dell'ultimo salvataggio per la barra del piano (dal 28/11/2026): "Salvato alle 11:57" se è di oggi,
 * "Salvato il 20 nov alle 16:30" se no, con l'anno solo se diverso da quello corrente. È un istante (non una
 * data del calendario), quindi qui si usano giorno e ora locali del browser.
 */
export function fraseUltimoSalvataggio(istante: string, adesso: Date = new Date()): string {
    const quando = new Date(istante)
    const ora = new Intl.DateTimeFormat('it-IT', { hour: '2-digit', minute: '2-digit' }).format(quando)
    const stessoGiorno = quando.getFullYear() === adesso.getFullYear()
        && quando.getMonth() === adesso.getMonth() && quando.getDate() === adesso.getDate()
    if (stessoGiorno) return `Salvato alle ${ora}`
    const anno = quando.getFullYear() === adesso.getFullYear() ? '' : ` ${quando.getFullYear()}`
    return `Salvato il ${quando.getDate()} ${MESI_BREVI_ITALIANI[quando.getMonth()]}${anno} alle ${ora}`
}

/** L'età sotto la data di nascita nelle form: vuota finché la data manca o non è valida. */
export function testoEta(dataNascita: string): string {
  const eta = calcolaEta(dataNascita)
  if (eta === null) return ''
  return eta === 0 ? 'Meno di un anno' : eta === 1 ? '1 anno' : `${eta} anni`
}
