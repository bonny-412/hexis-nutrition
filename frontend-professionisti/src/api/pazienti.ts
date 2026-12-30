import type { FormulaBmr } from './pianiAlimentari'
import { apiDownload, apiRequest } from './client'

export interface Paziente {
  id: string
  nome: string
  cognome: string
  codiceFiscale: string
  email: string
  telefono: string | null
  cellulare: string | null
  dataNascita: string | null
  sesso: string
  lavoro: string | null
  medicoRiferimento: string | null
  stileDiVita: 'SEDENTARIO' | 'POCO_ATTIVO' | 'ATTIVO' | 'MOLTO_ATTIVO' | 'ESTREMAMENTE_ATTIVO' | null
  note: string | null
  trattamenti: string | null
  statoAccount: 'MAI_INVITATO' | 'INVITATO' | 'ATTIVO'
  archiviato: boolean
  obiettivoUltimaVisita: 'DIMAGRIMENTO' | 'AUMENTO_PESO' | 'IPERTROFIA' | 'RICOMPOSIZIONE' | 'MANTENIMENTO' | 'PREPARAZIONE_SPORTIVA' | 'EDUCATIVO' | 'PATOLOGIA_CLINICA' | 'GRAVIDANZA_ALLATTAMENTO' | null
  dataUltimaVisita: string | null
  // Data della prima visita (risalendo dall'ultima) con lo stesso obiettivo dell'ultima visita:
  // da quando è impostato l'obiettivo attuale, non la data dell'ultima visita in sé.
  dataInizioObiettivo: string | null
  // Piano più di recente creazione del paziente, qualunque sia il suo stato (non solo l'attivo).
  pianoNome: string | null
  pianoStato: 'BOZZA' | 'ATTIVO' | 'CONCLUSO' | null
  pianoDataFine: string | null
  // Data/ora (ISO YYYY-MM-DDTHH:mm:ss) della prossima visita in agenda, se presente.
  prossimaVisita: string | null
}

export interface CriteriRicercaPazienti {
  pagina?: number
  dimensione?: number
  ordinaPer?: 'nome' | 'cognome' | 'dataNascita' | 'statoAccount' | 'dataUltimaVisita' | 'piano'
  direzione?: 'asc' | 'desc'
  ricerca?: string
  statoAccount?: Paziente['statoAccount']
  obiettivo?: NonNullable<Paziente['obiettivoUltimaVisita']>
  dataUltimaVisitaDa?: string
  dataUltimaVisitaA?: string
  archiviato?: boolean
  prossimaVisitaEntroGiorni?: 7 | 14 | 21 | 30
  senzaProssimaVisita?: boolean
  /** Senza un piano attivo né in bozza. */
  senzaPiano?: boolean
}

export interface PaginaPazienti {
  contenuto: Paziente[]
  paginaCorrente: number
  dimensionePagina: number
  totaleElementi: number
  totalePagine: number
}

export interface Circonferenze {
  vitaCm: number | null
  fianchiCm: number | null
  addomeCm: number | null
  braccioRilassatoCm: number | null
  cosciaCm: number | null
  polpaccioCm: number | null
  toraceCm: number | null
  braccioContrattoCm: number | null
  braccioRilassatoDominanteCm: number | null
  braccioContrattoDominanteCm: number | null
  cosciaDominanteCm: number | null
  polpaccioDominanteCm: number | null
}

export interface Plicometria {
  protocollo: 'JACKSON_POLLOCK_3' | 'JACKSON_POLLOCK_7' | 'DURNIN_WOMERSLEY_4' | 'FAULKNER_4' | 'SLAUGHTER_PEDIATRICO' | 'EVANS_ATLETI'
  etniaAtleta: 'CAUCASICO' | 'AFROAMERICANO' | null
  plicaPettoraleMm: number | null
  plicaAscellareMm: number | null
  plicaTricipitaleMm: number | null
  plicaBicipitaleMm: number | null
  plicaSottoscapolareMm: number | null
  plicaSoprailiacaMm: number | null
  plicaAddominaleMm: number | null
  plicaCosciaMm: number | null
  plicaPolpaccioMm: number | null
  percentualeGrassoCorporeo: number
  massaGrassaKg: number
  massaMagraKg: number
  fmi: number
  ffmi: number
}

/** Bioimpedenziometria di una visita: valori come li dà BodyGram, stessa forma in lettura e in scrittura. */
export interface Bia {
  origine: 'CSV' | 'MANUALE'
  /** AAAA-MM-GG. Data, peso e altezza dell'esame mancano se la BIA è scritta a mano. */
  dataEsame: string | null
  pesoEsameKg: number | null
  altezzaEsameCm: number | null
  rzOhm: number
  xcOhm: number
  angoloFase: number | null
  massaGrassaKg: number | null
  massaMagraKg: number | null
  massaMuscoloScheletricaKg: number | null
  acquaTotaleL: number | null
  acquaExtracellulareL: number | null
  metabolismoBasaleKcal: number | null
  /** a-LST e l-LST del referto. */
  tessutoMagroBracciaKg: number | null
  tessutoMagroGambeKg: number | null
  /** Idratazione tissutale e indice nutrizionale (CHI): non sono nel CSV, si scrivono a mano. */
  idratazionePerc: number | null
  indiceNutrizionale: number | null
}

export interface Visita {
  id: string
  dataVisita: string
  altezzaCm: number
  pesoKg: number
  bmi: number | null
  whr: number | null
  whtr: number | null
  mamcCm: number | null
  circonferenze: Circonferenze
  parteDominante: 'DESTRA' | 'SINISTRA' | null
  note: string | null
  obiettivo: 'DIMAGRIMENTO' | 'AUMENTO_PESO' | 'IPERTROFIA' | 'RICOMPOSIZIONE' | 'MANTENIMENTO' | 'PREPARAZIONE_SPORTIVA' | 'EDUCATIVO' | 'PATOLOGIA_CLINICA' | 'GRAVIDANZA_ALLATTAMENTO'
  plicometria: Plicometria | null
  bia: Bia | null
  /** Salvato con la visita. Nullo nelle visite più vecchie e per gli obiettivi senza calorie suggerite. */
  tdee: { bmrKcal: number; tdeeKcal: number; formula: FormulaBmr } | null
}

export interface CreaPlicometriaRequest {
  protocollo: 'JACKSON_POLLOCK_3' | 'JACKSON_POLLOCK_7' | 'DURNIN_WOMERSLEY_4' | 'FAULKNER_4' | 'SLAUGHTER_PEDIATRICO' | 'EVANS_ATLETI'
  etniaAtleta?: 'CAUCASICO' | 'AFROAMERICANO'
  plicaPettoraleMm?: number
  plicaAscellareMm?: number
  plicaTricipitaleMm?: number
  plicaBicipitaleMm?: number
  plicaSottoscapolareMm?: number
  plicaSoprailiacaMm?: number
  plicaAddominaleMm?: number
  plicaCosciaMm?: number
  plicaPolpaccioMm?: number
}

export interface CreaVisitaRequest {
  dataVisita?: string
  altezzaCm: number
  pesoKg: number
  circonferenzaVitaCm?: number
  circonferenzaFianchiCm?: number
  circonferenzaAddomeCm?: number
  circonferenzaBraccioRilassatoCm?: number
  circonferenzaCosciaCm?: number
  circonferenzaPolpaccioCm?: number
  circonferenzaToraceCm?: number
  circonferenzaBraccioContrattoCm?: number
  parteDominante?: 'DESTRA' | 'SINISTRA'
  circonferenzaBraccioRilassatoDominanteCm?: number
  circonferenzaBraccioContrattoDominanteCm?: number
  circonferenzaCosciaDominanteCm?: number
  circonferenzaPolpaccioDominanteCm?: number
  note?: string
  obiettivo?: 'DIMAGRIMENTO' | 'AUMENTO_PESO' | 'IPERTROFIA' | 'RICOMPOSIZIONE' | 'MANTENIMENTO' | 'PREPARAZIONE_SPORTIVA' | 'EDUCATIVO' | 'PATOLOGIA_CLINICA' | 'GRAVIDANZA_ALLATTAMENTO'
  plicometria?: CreaPlicometriaRequest
  bia?: Bia
}

export interface CreaPazienteRequest {
  nome: string
  cognome: string
  codiceFiscale: string
  email: string
  telefono?: string
  cellulare?: string
  dataNascita: string
  sesso: 'M' | 'F' | 'ALTRO'
  lavoro?: string
  medicoRiferimento?: string
  stileDiVita?: 'SEDENTARIO' | 'POCO_ATTIVO' | 'ATTIVO' | 'MOLTO_ATTIVO' | 'ESTREMAMENTE_ATTIVO'
  note?: string
  trattamenti?: string
  visita: CreaVisitaRequest
}

export interface AggiornaPazienteRequest {
  nome: string
  cognome: string
  codiceFiscale: string
  email: string
  telefono?: string
  cellulare?: string
  dataNascita: string
  sesso: 'M' | 'F' | 'ALTRO'
  lavoro?: string
  medicoRiferimento?: string
  stileDiVita?: 'SEDENTARIO' | 'POCO_ATTIVO' | 'ATTIVO' | 'MOLTO_ATTIVO' | 'ESTREMAMENTE_ATTIVO'
  note?: string
  trattamenti?: string
}

export function lista(): Promise<Paziente[]> {
  return apiRequest<Paziente[]>('/pazienti')
}

export async function conteggioAttivi(): Promise<number> {
  const risposta = await apiRequest<{ totale: number }>('/pazienti/conteggio-attivi')
  return risposta.totale
}

export function dettaglio(id: string): Promise<Paziente> {
  return apiRequest<Paziente>(`/pazienti/${id}`)
}

export function crea(request: CreaPazienteRequest, chiaveIdempotenza?: string): Promise<Paziente> {
  return apiRequest<Paziente>('/pazienti', { method: 'POST', body: request, chiaveIdempotenza })
}

export function aggiorna(id: string, request: AggiornaPazienteRequest): Promise<Paziente> {
  return apiRequest<Paziente>(`/pazienti/${id}`, { method: 'PUT', body: request })
}

export function invita(id: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${id}/invito`, { method: 'POST' })
}

export function archivia(id: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${id}/archivia`, { method: 'POST' })
}

export function deArchivia(id: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${id}/de-archivia`, { method: 'POST' })
}

export interface ArchiviatoDaRivedere {
  id: string
  nome: string
  cognome: string
  archiviatoIl: string
}

/** Archiviati da più di un anno, dal più vecchio, esclusi quelli tenuti nell'ultimo anno. */
export function archiviatiDaRivedere(): Promise<ArchiviatoDaRivedere[]> {
  return apiRequest<ArchiviatoDaRivedere[]>('/pazienti/archiviati-da-rivedere')
}

/** «Tieni»: resta archiviato e si ripropone dopo un altro anno. */
export function conserva(id: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${id}/conserva`, { method: 'POST' })
}

export function annullaConserva(id: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${id}/conserva`, { method: 'DELETE' })
}

/** Cosa sparirebbe eliminando il paziente; `statoGoogle` è null senza un collegamento a Google Calendar. */
export interface RiepilogoEliminazione {
  visite: number
  piani: number
  appuntamenti: number
  statoGoogle: 'ATTIVO' | 'DA_RIFARE' | 'SCOLLEGANDO' | 'SOSPESO' | null
}

export function riepilogoEliminazione(id: string): Promise<RiepilogoEliminazione> {
  return apiRequest<RiepilogoEliminazione>(`/pazienti/${id}/eliminazione`)
}

/** Definitivo, solo per un paziente archiviato (409 altrimenti). */
export function elimina(id: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${id}`, { method: 'DELETE' })
}

/** Lo ZIP con tutti i dati del paziente. */
export function esporta(id: string): Promise<{ blob: Blob; nomeFile: string | null }> {
  return apiDownload(`/pazienti/${id}/esportazione`)
}

export function cerca(criteri: CriteriRicercaPazienti = {}): Promise<PaginaPazienti> {
  const parametri = new URLSearchParams()
  if (criteri.pagina !== undefined) parametri.set('pagina', String(criteri.pagina))
  if (criteri.dimensione !== undefined) parametri.set('dimensione', String(criteri.dimensione))
  if (criteri.ordinaPer) parametri.set('ordinaPer', criteri.ordinaPer)
  if (criteri.direzione) parametri.set('direzione', criteri.direzione)
  if (criteri.ricerca) parametri.set('ricerca', criteri.ricerca)
  if (criteri.statoAccount) parametri.set('statoAccount', criteri.statoAccount)
  if (criteri.obiettivo) parametri.set('obiettivo', criteri.obiettivo)
  if (criteri.dataUltimaVisitaDa) parametri.set('dataUltimaVisitaDa', criteri.dataUltimaVisitaDa)
  if (criteri.dataUltimaVisitaA) parametri.set('dataUltimaVisitaA', criteri.dataUltimaVisitaA)
  if (criteri.archiviato !== undefined) parametri.set('archiviato', String(criteri.archiviato))
  if (criteri.prossimaVisitaEntroGiorni) parametri.set('prossimaVisitaEntroGiorni', String(criteri.prossimaVisitaEntroGiorni))
  if (criteri.senzaProssimaVisita) parametri.set('senzaProssimaVisita', 'true')
  if (criteri.senzaPiano) parametri.set('senzaPiano', 'true')

  const query = parametri.toString()
  return apiRequest<PaginaPazienti>(`/pazienti/ricerca${query ? `?${query}` : ''}`)
}

export interface VisitaStorico {
  visita: Visita
  /** 0 = la più recente. */
  posizione: number
  deltaPesoKg: number | null
  deltaPercentualeGrasso: number | null
}

export interface PaginaStoricoVisite {
  contenuto: VisitaStorico[]
  paginaCorrente: number
  dimensionePagina: number
  totaleElementi: number
  totalePagine: number
}

export function storicoVisite(id: string, pagina: number, dimensione: number): Promise<PaginaStoricoVisite> {
  return apiRequest<PaginaStoricoVisite>(`/pazienti/${id}/visite/storico?pagina=${pagina}&dimensione=${dimensione}`)
}

export function visite(id: string): Promise<Visita[]> {
  return apiRequest<Visita[]>(`/pazienti/${id}/visite`)
}

export function creaVisita(
  pazienteId: string,
  request: CreaVisitaRequest,
  appuntamentoId?: string,
  chiaveIdempotenza?: string,
): Promise<Visita> {
  const query = appuntamentoId ? `?appuntamentoId=${encodeURIComponent(appuntamentoId)}` : ''
  return apiRequest<Visita>(`/pazienti/${pazienteId}/visite${query}`, { method: 'POST', body: request, chiaveIdempotenza })
}

export function dettaglioVisita(pazienteId: string, visitaId: string): Promise<Visita> {
  return apiRequest<Visita>(`/pazienti/${pazienteId}/visite/${visitaId}`)
}

export function aggiornaVisita(pazienteId: string, visitaId: string, request: CreaVisitaRequest): Promise<Visita> {
  return apiRequest<Visita>(`/pazienti/${pazienteId}/visite/${visitaId}`, { method: 'PUT', body: request })
}

export function eliminaVisita(pazienteId: string, visitaId: string): Promise<void> {
  return apiRequest<void>(`/pazienti/${pazienteId}/visite/${visitaId}`, { method: 'DELETE' })
}
