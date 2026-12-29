import { ApiError, apiRequest } from './client'

export type ModalitaPiano = 'PASTI' | 'MACRO' | 'ESEMPI'
/** CONCLUSO = piano terminato a mano o con data di fine passata: per il professionista sono la stessa cosa. */
export type StatoPiano = 'BOZZA' | 'ATTIVO' | 'CONCLUSO'
/** BODYGRAM: metabolismo basale letto dalla BIA, non calcolato da noi. */
export type FormulaBmr = 'BODYGRAM' | 'KATCH_MCARDLE' | 'MIFFLIN_ST_JEOR'
export type GiornoSettimana = 'LUNEDI' | 'MARTEDI' | 'MERCOLEDI' | 'GIOVEDI' | 'VENERDI' | 'SABATO' | 'DOMENICA'
export type TipoPasto = 'COLAZIONE' | 'SPUNTINO_MATTINA' | 'PRANZO' | 'SPUNTINO_POMERIGGIO' | 'CENA' | 'ALTRO'

export interface RigaAlimento {
  id: string
  alimentoId: string | null
  nome: string
  kcal100g: number
  proteine100g: number
  carboidrati100g: number
  grassi100g: number
  zuccheri100g: number | null
  fibre100g: number | null
  ferro100mg: number | null
  calcio100mg: number | null
  acqua100g: number | null
  grammi: number
}

export interface Pasto {
  id: string
  giornoSettimana: GiornoSettimana
  nome: string
  tipo: TipoPasto
  nota: string | null
  ordine: number
  righe: RigaAlimento[]
}

export interface GiornoMacroTarget {
  giornoSettimana: GiornoSettimana
  kcalTarget: number | null
  proteineTarget: number | null
  carboidratiTarget: number | null
  grassiTarget: number | null
  nota: string | null
}

export interface Esempio {
  id: string
  tipoPasto: TipoPasto
  nome: string
  nota: string | null
  ordine: number
  righe: RigaAlimento[]
}

export interface PianoAlimentare {
  id: string
  pazienteId: string
  pazienteNomeCompleto: string
  pazienteNome: string
  pazienteCognome: string
  /** Con il paziente archiviato il piano è in sola lettura: il server rifiuta le modifiche (400). */
  pazienteArchiviato: boolean
  nome: string
  modalita: ModalitaPiano
  stato: StatoPiano
  dataInizio: string
  dataFine: string | null
  obiettivoKcal: number | null
  obiettivoKcalSuggerito: number | null
  bmrCalcolato: number | null
  tdeeCalcolato: number | null
  formulaBmrUsata: FormulaBmr | null
  sottoSogliaSicurezza: boolean
  pasti: Pasto[]
  giorniMacroTarget: GiornoMacroTarget[]
  esempi: Esempio[]
  /** Blocco ottimistico: va rimandata nel PUT, il backend risponde 409 se nel frattempo è cambiata. */
  versione: number
  /** Ultimo salvataggio o attivazione (ISO, dal 28/11/2026): "Salvato il … alle …" nella barra del piano. */
  aggiornatoIl: string
}

export interface CreaPianoAlimentareRequest {
  pazienteId: string
  nome: string
  modalita: ModalitaPiano
  dataInizio?: string
}

export interface RigaAlimentoRequest {
  alimentoId: string | null
  nome: string
  kcal100g: number
  proteine100g: number
  carboidrati100g: number
  grassi100g: number
  zuccheri100g: number | null
  fibre100g: number | null
  ferro100mg: number | null
  calcio100mg: number | null
  acqua100g: number | null
  grammi: number
}

export interface PastoRequest {
  giornoSettimana: GiornoSettimana
  nome: string
  tipo: TipoPasto
  nota: string | null
  righe: RigaAlimentoRequest[]
}

export interface GiornoMacroTargetRequest {
  giornoSettimana: GiornoSettimana
  kcalTarget: number | null
  proteineTarget: number | null
  carboidratiTarget: number | null
  grassiTarget: number | null
  nota: string | null
}

export interface EsempioRequest {
  tipoPasto: TipoPasto
  nome: string
  nota: string | null
  righe: RigaAlimentoRequest[]
}

export interface AggiornaPianoAlimentareRequest {
  /** Cambia la modalità: ammesso solo per piani in bozza (409 altrimenti). */
  modalita?: ModalitaPiano
  nome: string
  dataFine: string | null
  obiettivoKcal: number | null
  pasti: PastoRequest[] | null
  giorniMacroTarget: GiornoMacroTargetRequest[] | null
  esempi: EsempioRequest[] | null
  /** Versione del piano letta dal client (vedi `PianoAlimentare.versione`). */
  versione?: number
}

export interface CriteriRicercaPianiAlimentari {
  pagina?: number
  dimensione?: number
  ordinaPer?: 'nome' | 'dataInizio' | 'dataFine' | 'aggiornatoIl'
  direzione?: 'asc' | 'desc'
  ricerca?: string
  stato?: StatoPiano
  pazienteId?: string
  escludiAttivo?: boolean
  escludiBozze?: boolean
  /** Estremi inclusivi in formato ISO `AAAA-MM-GG`; i piani senza data di fine sono esclusi se si filtra per data di fine. */
  dataInizioDa?: string
  dataInizioA?: string
  dataFineDa?: string
  dataFineA?: string
}

export interface PianoAlimentareRigaLista {
  id: string
  pazienteNomeCompleto: string
  // null solo se il paziente non esiste più (il nome completo è allora "—").
  pazienteNome: string | null
  pazienteCognome: string | null
  /** Sotto il nome nella lista piani, come nella lista pazienti. */
  pazienteEmail: string | null
  nome: string
  stato: StatoPiano
  obiettivoKcal: number | null
  modalita: ModalitaPiano
  dataInizio: string
  dataFine: string | null
}

export interface PaginaPianiAlimentari {
  contenuto: PianoAlimentareRigaLista[]
  paginaCorrente: number
  dimensionePagina: number
  totaleElementi: number
  totalePagine: number
}

export function crea(request: CreaPianoAlimentareRequest, chiaveIdempotenza?: string): Promise<PianoAlimentare> {
  return apiRequest<PianoAlimentare>('/piani-alimentari', { method: 'POST', body: request, chiaveIdempotenza })
}

export function dettaglio(id: string): Promise<PianoAlimentare> {
  return apiRequest<PianoAlimentare>(`/piani-alimentari/${id}`)
}

/**
 * Conflitto di concorrenza sul piano: un'altra scheda l'ha salvato dopo che lo si è letto
 * (`PIANO_MODIFICATO_ALTROVE`) o nel frattempo è stato attivato un altro piano dello stesso
 * paziente (`PIANO_GIA_ATTIVO`), o il piano non si può attivare, ad esempio perché inizia in una data
 * futura (`PIANO_NON_ATTIVABILE`). Il messaggio arriva dal backend, pronto da mostrare.
 */
export class ConflittoPianoError extends Error {
  readonly codice: 'PIANO_MODIFICATO_ALTROVE' | 'PIANO_GIA_ATTIVO' | 'PIANO_NON_ATTIVABILE'

  constructor(codice: ConflittoPianoError['codice'], messaggio: string) {
    super(messaggio)
    this.codice = codice
  }
}

async function intercettaConflitto<T>(chiamata: Promise<T>): Promise<T> {
  try {
    return await chiamata
  } catch (errore) {
    if (errore instanceof ApiError && errore.status === 409) {
      let corpo: { codice?: string; message?: string } = {}
      try {
        corpo = JSON.parse(errore.message)
      } catch {
        // corpo non JSON: è un altro 409 (piano non modificabile), lo si lascia passare
      }
      if (corpo.codice === 'PIANO_MODIFICATO_ALTROVE' || corpo.codice === 'PIANO_GIA_ATTIVO'
        || corpo.codice === 'PIANO_NON_ATTIVABILE') {
        throw new ConflittoPianoError(corpo.codice, corpo.message ?? 'Il piano è cambiato nel frattempo.')
      }
    }
    throw errore
  }
}

export function aggiorna(id: string, request: AggiornaPianoAlimentareRequest): Promise<PianoAlimentare> {
  return intercettaConflitto(apiRequest<PianoAlimentare>(`/piani-alimentari/${id}`, { method: 'PUT', body: request }))
}

export function attiva(id: string): Promise<void> {
  return intercettaConflitto(apiRequest<void>(`/piani-alimentari/${id}/attiva`, { method: 'POST' }))
}

export interface NotaPiano {
  id: string
  pianoId: string
  /** Data scelta dal professionista, formato ISO `AAAA-MM-GG`. */
  data: string
  autore: string
  testo: string
  createdAt: string
}

export function noteDelPiano(pianoId: string): Promise<NotaPiano[]> {
  return apiRequest<NotaPiano[]>(`/piani-alimentari/${pianoId}/note`)
}

export function aggiungiNota(
  pianoId: string,
  richiesta: { data: string; testo: string },
  chiaveIdempotenza?: string,
): Promise<NotaPiano> {
  return apiRequest<NotaPiano>(`/piani-alimentari/${pianoId}/note`, { method: 'POST', body: richiesta, chiaveIdempotenza })
}

export function eliminaNota(pianoId: string, notaId: string): Promise<void> {
  return apiRequest<void>(`/piani-alimentari/${pianoId}/note/${notaId}`, { method: 'DELETE' })
}

export function elimina(id: string): Promise<void> {
  return apiRequest<void>(`/piani-alimentari/${id}`, { method: 'DELETE' })
}

export function cerca(criteri: CriteriRicercaPianiAlimentari = {}): Promise<PaginaPianiAlimentari> {
  const parametri = new URLSearchParams()
  if (criteri.pagina !== undefined) parametri.set('pagina', String(criteri.pagina))
  if (criteri.dimensione !== undefined) parametri.set('dimensione', String(criteri.dimensione))
  if (criteri.ordinaPer) parametri.set('ordinaPer', criteri.ordinaPer)
  if (criteri.direzione) parametri.set('direzione', criteri.direzione)
  if (criteri.ricerca) parametri.set('ricerca', criteri.ricerca)
  if (criteri.stato) parametri.set('stato', criteri.stato)
  if (criteri.pazienteId) parametri.set('pazienteId', criteri.pazienteId)
  if (criteri.escludiAttivo) parametri.set('escludiAttivo', 'true')
  if (criteri.escludiBozze) parametri.set('escludiBozze', 'true')
  if (criteri.dataInizioDa) parametri.set('dataInizioDa', criteri.dataInizioDa)
  if (criteri.dataInizioA) parametri.set('dataInizioA', criteri.dataInizioA)
  if (criteri.dataFineDa) parametri.set('dataFineDa', criteri.dataFineDa)
  if (criteri.dataFineA) parametri.set('dataFineA', criteri.dataFineA)

  const query = parametri.toString()
  return apiRequest<PaginaPianiAlimentari>(`/piani-alimentari/ricerca${query ? `?${query}` : ''}`)
}
