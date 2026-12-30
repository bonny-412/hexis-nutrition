export class ApiError extends Error {
  readonly status: number
  /** Codice applicativo letto dal JSON di errore (es. DUE_FATTORI_DA_CONFIGURARE), se il backend lo manda. */
  readonly codice?: string

  constructor(status: number, message: string, codice?: string) {
    super(message)
    this.status = status
    this.codice = codice
  }
}

export class ErroreRete extends Error {
  constructor(causa: unknown) {
    super('Server non raggiungibile', { cause: causa })
  }
}

/** Il server non ha risposto entro TIMEOUT_MS: per chi chiama è un errore di rete (bug S6 della verifica 3). */
export class ErroreTimeout extends ErroreRete {
  constructor() {
    super('timeout')
    this.message = 'Il server non ha risposto in tempo'
  }
}

// Senza un limite, una richiesta senza risposta lasciava "Salvataggio…" acceso per sempre.
export const TIMEOUT_MS = 30_000

export function eErroreConnessione(errore: unknown) {
  return errore instanceof ErroreRete || (errore instanceof ApiError && errore.status >= 500)
}

const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

let getToken: () => string | null = () => null
let onUnauthorized: () => void = () => {}
let onDueFattoriDaConfigurare: () => void = () => {}

export const CODICE_DUE_FATTORI_DA_CONFIGURARE = 'DUE_FATTORI_DA_CONFIGURARE'

export function configureApiClient(options: {
  getToken: () => string | null
  onUnauthorized: () => void
  onDueFattoriDaConfigurare?: () => void
}) {
  getToken = options.getToken
  onUnauthorized = options.onUnauthorized
  onDueFattoriDaConfigurare = options.onDueFattoriDaConfigurare ?? (() => {})
}

function leggiCodice(testo: string): string | undefined {
  try {
    const corpo: unknown = JSON.parse(testo)
    const codice = (corpo as { codice?: unknown } | null)?.codice
    return typeof codice === 'string' ? codice : undefined
  } catch {
    return undefined
  }
}

interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  /**
   * Chiave che identifica una creazione: se la stessa richiesta arriva due volte (risposta persa e nuovo
   * tentativo) il backend non crea un doppione e restituisce la risposta della prima (bug S4 della verifica 3).
   */
  chiaveIdempotenza?: string
}

/** Manda la richiesta e gestisce ciò che vale per tutte: token, limite di tempo, sessione scaduta, errori. */
async function richiedi(path: string, options: ApiRequestOptions = {}): Promise<Response> {
  const token = getToken()
  const controllo = new AbortController()
  const timer = setTimeout(() => controllo.abort(), TIMEOUT_MS)
  let response: Response
  try {
    response = await fetch(BASE_URL + path, {
      method: options.method ?? 'GET',
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...(options.chiaveIdempotenza ? { 'Idempotency-Key': options.chiaveIdempotenza } : {}),
      },
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controllo.signal,
    })
  } catch (errore: unknown) {
    throw controllo.signal.aborted ? new ErroreTimeout() : new ErroreRete(errore)
  } finally {
    clearTimeout(timer)
  }

  if (response.status === 401) {
    // Solo una richiesta autenticata vuol dire "sessione scaduta": il 401 del login sono credenziali sbagliate.
    if (token) {
      // Se nel frattempo il token è stato sostituito (cambio password, secondo fattore), questo 401 riguarda quello
      // vecchio: la sessione in uso è valida.
      if (getToken() === token) onUnauthorized()
      throw new ApiError(401, 'Sessione scaduta')
    }
    // Senza token (login e codice) il corpo dice perché: password o codice errati, sfida scaduta.
    const testo = await response.text()
    throw new ApiError(401, testo || 'Sessione scaduta', leggiCodice(testo))
  }

  if (!response.ok) {
    const testo = await response.text()
    const codice = leggiCodice(testo)
    // Obbligo del secondo fattore (spec §11): il professionista autenticato deve configurarlo prima di proseguire.
    if (response.status === 403 && token && codice === CODICE_DUE_FATTORI_DA_CONFIGURARE) onDueFattoriDaConfigurare()
    throw new ApiError(response.status, testo || 'Errore imprevisto', codice)
  }
  return response
}

export async function apiRequest<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  const response = await richiedi(path, options)

  // Risposte senza corpo: non solo 204, anche 202 (scollegamento di Google Calendar, avviato in sottofondo).
  const testo = response.status === 204 ? '' : await response.text()
  if (testo === '') {
    return undefined as T
  }

  return JSON.parse(testo) as T
}

/** Scarica un file. Il nome è quello deciso dal server, null se non lo manda. */
export async function apiDownload(path: string): Promise<{ blob: Blob; nomeFile: string | null }> {
  const response = await richiedi(path)
  const nomeFile = /filename="([^"]+)"/.exec(response.headers.get('Content-Disposition') ?? '')?.[1] ?? null
  return { blob: await response.blob(), nomeFile }
}
