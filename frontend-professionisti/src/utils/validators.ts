// REGEX
export const REGEX_NUMERO_INTERO = /^\d{1,3}$/
export const REGEX_TELEFONO = /^\d{10}$/
export const REGEX_NOME = /^[A-Za-zÀ-ÖØ-öø-ÿ' -]+$/
export const REGEX_NUMERO_DECIMALE_ITALIANO = /^\d{1,4}(,\d{1,2})?$/
export const REGEX_EMAIL = /^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/
export const REGEX_CODICE_FISCALE = /^[A-Z0-9]{16}$/

// PARSERS
export function numeroItaliano(valore: string): number {
    return Number(valore.replace(',', '.'))
}

export function numeroItalianoOpzionale(valore: string): number | undefined {
    return valore ? numeroItaliano(valore) : undefined
}

// FILTRI SULL'INPUT
export function filtraLettere(valore: string): string {
    return valore.replace(/[^A-Za-zÀ-ÖØ-öø-ÿ' -]/g, '')
}

export function filtraSoloCifre(valore: string, maxCifre: number): string {
    return valore.replace(/\D/g, '').slice(0, maxCifre)
}

export function filtraDecimaleItaliano(valore: string): string {
    // Il punto è accettato come separatore decimale alternativo (es. tastierino numerico,
    // che su molte configurazioni Windows invia "." indipendentemente dal layout) e
    // normalizzato a virgola, così il valore mostrato/salvato resta sempre in formato italiano.
    const pulito = valore.replace(/\./g, ',').replace(/[^\d,]/g, '')
    const indiceVirgola = pulito.indexOf(',')
    if (indiceVirgola === -1) {
        return pulito.slice(0, 4)
    }
    const intero = pulito.slice(0, indiceVirgola).slice(0, 4)
    const decimali = pulito.slice(indiceVirgola + 1).replace(/,/g, '').slice(0, 2)
    return `${intero},${decimali}`
}

/**
 * Kcal: solo numeri interi (max 4 cifre). Un valore incollato con i decimali perde la parte decimale invece di
 * unire le cifre (350,5 → 350, non 3505); "2.287" incollato è un separatore delle migliaia.
 */
export function filtraKcal(valore: string): string {
    const testo = valore.trim().replace(/^(\d{1,3})\.(\d{3})(?=,|$)/, '$1$2')
    return (testo.split(/[.,]/)[0] ?? '').replace(/\D/g, '').slice(0, 4)
}

/** Kcal salvate con i decimali (piani e alimenti di prima) → testo intero per un campo. */
export function kcalPerCampo(valore: number | null | undefined): string {
    return valore === null || valore === undefined ? '' : String(Math.round(valore))
}

const TASTI_NAVIGAZIONE_CONSENTITI = new Set([
    'Backspace', 'Delete', 'Tab', 'Escape', 'Enter',
    'ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End',
])

/**
 * Handler `@keydown` che impedisce fisicamente di digitare un carattere non numerico
 * (cifre, virgola o punto — quest'ultimo normalizzato a virgola da `filtraDecimaleItaliano`),
 * invece di affidarsi solo al filtro post-digitazione su `@update:model-value` (che pulisce
 * comunque anche un incolla da appunti). Lascia passare le combinazioni con modificatore
 * (copia/incolla/seleziona tutto), i tasti di navigazione/cancellazione, e qualunque tasto
 * il cui `key` non sia un singolo carattere stampabile (tastiere virtuali/IME mobile spesso
 * riportano valori come "Unidentified"/"Process": bloccarli impedirebbe di scrivere del tutto).
 */
export function bloccaTastoNonNumerico(evento: KeyboardEvent): void {
    if (evento.ctrlKey || evento.metaKey || evento.altKey) return
    if (TASTI_NAVIGAZIONE_CONSENTITI.has(evento.key)) return
    if (evento.key.length !== 1) return
    if (/^[0-9,.]$/.test(evento.key)) return
    evento.preventDefault()
}

/** Come `bloccaTastoNonNumerico`, ma per i campi interi: ferma anche virgola e punto. */
export function bloccaTastoNonIntero(evento: KeyboardEvent): void {
    if (!evento.ctrlKey && !evento.metaKey && !evento.altKey && /^[,.]$/.test(evento.key)) evento.preventDefault()
    else bloccaTastoNonNumerico(evento)
}

export function filtraEmail(valore: string): string {
    return valore.replace(/[^a-zA-Z0-9._%+\-@]/g, '')
}

export function filtraCodiceFiscale(valore: string): string {
    return valore.replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, 16)
}

export function capitalizzaPrimaLettera(valore: string): string {
    return valore.charAt(0).toUpperCase() + valore.slice(1)
}

export function componiFiltri(...filtri: Array<(valore: string) => string>): (valore: string) => string {
    return (valore) => filtri.reduce((risultato, filtro) => filtro(risultato), valore)
}

export const filtraNome = componiFiltri(filtraLettere, capitalizzaPrimaLettera)

// REGOLATORI ERRORE / VALIDATORI
export function erroreNome(valore: string): string | undefined {
    if (!valore.trim()) return 'Il nome è obbligatorio.'
    if (!REGEX_NOME.test(valore)) return 'Il nome può contenere solo lettere.'
    return undefined
}

export function erroreCognome(valore: string): string | undefined {
    if (!valore.trim()) return 'Il cognome è obbligatorio.'
    if (!REGEX_NOME.test(valore)) return 'Il cognome può contenere solo lettere.'
    return undefined
}

export function erroreCodiceFiscale(valore: string): string | undefined {
    if (!valore.trim()) return 'Il codice fiscale è obbligatorio.'
    if (!REGEX_CODICE_FISCALE.test(valore)) return 'Il codice fiscale deve avere 16 caratteri alfanumerici.'
    return undefined
}

export function erroreEmail(valore: string): string | undefined {
    if (!valore.trim()) return "L'email è obbligatoria."
    if (!REGEX_EMAIL.test(valore)) return "Inserisci un'email valida."
    return undefined
}

export function erroreTelefono(valore: string): string | undefined {
    if (valore && !REGEX_TELEFONO.test(valore)) return 'Il telefono deve contenere 10 cifre numeriche.'
    return undefined
}

export function erroreCellulare(valore: string): string | undefined {
    if (valore && !REGEX_TELEFONO.test(valore)) return 'Il cellulare deve contenere 10 cifre numeriche.'
    return undefined
}

/** Prima data di nascita ammessa: scrivendo a mano, un anno battuto male («0198») non deve passare. */
export const DATA_NASCITA_MIN = '1900-01-01'

export function erroreDataNascita(valore: string, nonValida = false): string | undefined {
    // Testo scritto che non è una data, o è nel futuro: non è un campo vuoto.
    if (nonValida) return 'Inserisci una data di nascita valida, non futura.'
    if (!valore.trim()) return 'La data di nascita è obbligatoria.'
    return undefined
}

export function erroreDataVisita(valore: string, oggi: string): string | undefined {
    if (valore > oggi) return 'La data della visita non può essere futura.'
    return undefined
}

export function erroreDataInizioPiano(valore: string, nonValida = false): string | undefined {
    if (nonValida) return 'La data di partenza non è valida.'
    if (!valore.trim()) return 'La data di partenza è obbligatoria.'
    return undefined
}

export function erroreDataFinePiano(valore: string, dataInizio?: string, nonValida = false): string | undefined {
    // Testo scritto che non è una data (31/02/2027): non è un campo vuoto (bug 08 del collaudo).
    if (nonValida) return 'La data di fine non è valida.'
    if (!valore.trim()) return 'La data di fine è obbligatoria.'
    if (dataInizio && valore <= dataInizio) return 'La data di fine deve essere successiva alla data di partenza.'
    return undefined
}

export function erroreSesso(valore: string): string | undefined {
    if (!valore) return 'Il sesso è obbligatorio.'
    return undefined
}

export function erroreAltezza(valore: string): string | undefined {
    if (!valore.trim()) return "L'altezza è obbligatoria."
    if (!REGEX_NUMERO_INTERO.test(valore)) return 'Inserisci un numero intero (es. 178).'
    if (Number(valore) < 50) return "L'altezza deve essere almeno 50 cm."
    if (Number(valore) > 300) return "L'altezza può essere al massimo 300 cm."
    return undefined
}

export function errorePeso(valore: string): string | undefined {
    if (!valore.trim()) return 'Il peso è obbligatorio.'
    if (!REGEX_NUMERO_DECIMALE_ITALIANO.test(valore)) return 'Inserisci un numero valido (es. 78,50).'
    if (numeroItaliano(valore) <= 0) return 'Il peso deve essere maggiore di 0 kg.'
    return undefined
}

export function erroreCirconferenza(valore: string): string | undefined {
    if (valore && !REGEX_NUMERO_DECIMALE_ITALIANO.test(valore)) return 'Inserisci un numero valido (es. 95,50).'
    if (valore && numeroItaliano(valore) <= 0) return 'La misura deve essere maggiore di 0 cm.'
    return undefined
}

export function erroreNumeroDecimale(valore: string): string | undefined {
    if (valore && !REGEX_NUMERO_DECIMALE_ITALIANO.test(valore)) return 'Inserisci un numero valido (es. 12,50).'
    return undefined
}

export function erroreNumeroDecimaleObbligatorio(valore: string): string | undefined {
    if (!valore.trim()) return 'Il valore è obbligatorio.'
    return erroreNumeroDecimale(valore)
}

export function erroreNomeAlimento(valore: string): string | undefined {
    if (!valore.trim()) return 'Il nome è obbligatorio.'
    return undefined
}

export function erroreCategoriaAlimento(valore: string): string | undefined {
    if (!valore.trim()) return 'La categoria è obbligatoria.'
    return undefined
}

/** Kcal: obbligatorie e intere. */
export function erroreKcal(valore: string): string | undefined {
    if (!valore.trim()) return 'Il valore è obbligatorio.'
    if (!/^\d{1,4}$/.test(valore)) return 'Inserisci un numero intero (es. 350).'
    return undefined
}

/** Obiettivo calorico del piano: obbligatorio, intero e maggiore di zero, come nel backend (bug 10 del collaudo). */
export function erroreObiettivoKcal(valore: string): string | undefined {
    if (valore.trim() && numeroItaliano(valore) <= 0) return "L'obiettivo deve essere maggiore di 0 kcal."
    return erroreKcal(valore)
}

/**
 * Grammi di un alimento nel piano. `negativo` è vero quando nel testo incollato c'era un meno: il filtro lo
 * toglierebbe e -10 diventerebbe 10 senza avviso (bug 06). Una porzione deve essere maggiore di 0 (bug 07).
 */
export function erroreGrammiPorzione(valore: string, negativo = false): string | undefined {
    if (negativo) return 'La quantità non può essere negativa.'
    if (!valore.trim()) return 'Inserisci la quantità.'
    if (!REGEX_NUMERO_DECIMALE_ITALIANO.test(valore)) return 'Inserisci un numero valido (es. 62,5).'
    if (numeroItaliano(valore) <= 0) return 'La quantità deve essere maggiore di 0 g.'
    return undefined
}

/** Stesse regole del backend (reset e cambio password): da 8 a 72 caratteri, non solo spazi. */
export function erroreNuovaPassword(valore: string): string | undefined {
    if (!valore.trim()) return 'La nuova password è obbligatoria.'
    if (valore.length < 8) return 'La password deve avere almeno 8 caratteri.'
    if (valore.length > 72) return 'La password può avere al massimo 72 caratteri.'
    return undefined
}

export function erroreConfermaPassword(valore: string, nuovaPassword: string): string | undefined {
    if (!valore) return 'Ripeti la nuova password.'
    if (valore !== nuovaPassword) return 'Le due password non coincidono.'
    return undefined
}
