import { defineStore } from 'pinia'
import { ref } from 'vue'
import * as authApi from '@/api/auth'
import { ApiError, eErroreConnessione } from '@/api/client'
import * as dispositivi from '@/utils/dispositiviRicordati'

const STORAGE_KEY = 'hexis-auth-token'

interface Professionista {
  id: string
  nome: string
  cognome: string
  email: string
  ruolo: string
  // Stato dell'accesso a due fattori (spec §14): c'è solo per i professionisti, dopo `GET /auth/me`.
  dueFattoriDisponibile?: boolean
  dueFattoriAttivo?: boolean
  dueFattoriObbligatorio?: boolean
  codiciRecuperoRimasti?: number
  dueFattoriAttivoDal?: string | null
}

export type EsitoPassword = 'fatto' | { sfida: string; scadeIl: string }
export type CodiceAccesso = { codice: string } | { codiceRecupero: string }

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(
    localStorage.getItem(STORAGE_KEY) ?? sessionStorage.getItem(STORAGE_KEY),
  )
  const professionista = ref<Professionista | null>(null)
  // Sessione scaduta mentre si lavora (bug S5 della verifica 3): il token non vale più, ma si resta sulla pagina
  // con i dati inseriti e si chiede la password sopra di essa (SessioneScadutaDialog), invece di portare al login.
  const sessioneScaduta = ref(false)
  let ricordamiSessioneScaduta = true
  // Il backend ha risposto 403 DUE_FATTORI_DA_CONFIGURARE (spec §11): l'app porta alla configurazione.
  const dueFattoriDaConfigurare = ref(false)
  // Accesso con un codice di recupero (spec §7): una finestra invita a riconfigurare l'app di autenticazione.
  const avvisoCodiceRecupero = ref<{ rimasti: number } | null>(null)

  // Accesso in due passi: email e scelta "Ricordami" della password già verificata, per il passo del codice.
  // `idAtteso` c'è solo nel riaccesso a sessione scaduta: deve tornare la stessa persona (spec §12).
  let accessoInCorso: { email: string; ricordami: boolean; idAtteso?: string } | null = null

  function chiudiAvvisoCodiceRecupero() {
    avvisoCodiceRecupero.value = null
  }

  function logout() {
    dueFattoriDaConfigurare.value = false
    avvisoCodiceRecupero.value = null
    accessoInCorso = null
    token.value = null
    professionista.value = null
    sessioneScaduta.value = false
    localStorage.removeItem(STORAGE_KEY)
    sessionStorage.removeItem(STORAGE_KEY)
  }

  /** Il token è scaduto durante la sessione: lo si toglie, ma si tiene il professionista per chiedergli la password. */
  function segnalaSessioneScaduta() {
    if (sessioneScaduta.value) return
    ricordamiSessioneScaduta = localStorage.getItem(STORAGE_KEY) !== null
    // Si toglie solo il proprio token: un'altra scheda può averne già salvato uno nuovo (cambio password).
    for (const storage of [localStorage, sessionStorage]) {
      if (storage.getItem(STORAGE_KEY) === token.value) storage.removeItem(STORAGE_KEY)
    }
    token.value = null
    sessioneScaduta.value = true
  }

  /** Nuovo accesso dalla finestra "Sessione scaduta", con la stessa email e la stessa scelta di "Ricordami". */
  async function riaccedi(password: string): Promise<EsitoPassword> {
    if (!professionista.value) throw new Error('Nessuna sessione da riprendere')
    return avviaAccesso(professionista.value.email, password, ricordamiSessioneScaduta, professionista.value.id)
  }

  /** Secondo passo del riaccesso a sessione scaduta. */
  function riaccediConCodice(sfida: string, codice: CodiceAccesso, ricordaDispositivo: boolean) {
    return confermaCodice(sfida, codice, ricordaDispositivo)
  }

  function salvaToken(nuovoToken: string, ricordami: boolean) {
    token.value = nuovoToken
    const storage = ricordami ? localStorage : sessionStorage
    storage.setItem(STORAGE_KEY, nuovoToken)
  }

  /** JWT nuovo dell'attivazione del secondo fattore: resta nello stesso storage del precedente. */
  function sostituisciToken(nuovoToken: string) {
    // Con un 401 arrivato prima, lo storage è già vuoto: vale la scelta "Ricordami" annotata allora.
    const persistente = sessioneScaduta.value ? ricordamiSessioneScaduta : localStorage.getItem(STORAGE_KEY) !== null
    salvaToken(nuovoToken, persistente)
    if (!persistente) localStorage.removeItem(STORAGE_KEY)
    dueFattoriDaConfigurare.value = false
    // Una richiesta col vecchio token può aver preso 401 prima della sostituzione: il nuovo token vale, niente "Sessione scaduta".
    sessioneScaduta.value = false
  }

  async function caricaProfilo() {
    professionista.value = await authApi.me()
  }

  /** Attivazione appena confermata: il profilo locale lo sa subito, anche se la rilettura da `/auth/me` poi fallisce. */
  function segnaDueFattoriAttivo() {
    if (!professionista.value) return
    professionista.value = { ...professionista.value, dueFattoriAttivo: true, dueFattoriAttivoDal: new Date().toISOString() }
  }

  /** Disattivazione appena riuscita (riconfigurazione): il profilo locale lo sa subito, anche se la rilettura da `/auth/me` poi fallisce. */
  function segnaDueFattoriDisattivo() {
    if (!professionista.value) return
    professionista.value = { ...professionista.value, dueFattoriAttivo: false, dueFattoriAttivoDal: null, codiciRecuperoRimasti: 0 }
  }

  /** Rilegge il profilo (stato del secondo fattore compreso) dopo un'attivazione, una disattivazione o nuovi codici. */
  function aggiornaProfilo() {
    return caricaProfilo()
  }

  /** Token ottenuto: lo si salva e si carica il profilo. Nel riaccesso la persona deve essere la stessa di prima. */
  async function concludiAccesso(nuovoToken: string, ricordami: boolean, idAtteso?: string) {
    salvaToken(nuovoToken, ricordami)
    accessoInCorso = null
    if (idAtteso) {
      const profiloNuovo = await authApi.me()
      if (profiloNuovo.id !== idAtteso) {
        logout()
        throw new ApiError(403, 'Questo account è diverso da quello della sessione scaduta')
      }
      professionista.value = profiloNuovo
      sessioneScaduta.value = false
      return
    }
    await caricaProfilo()
  }

  async function avviaAccesso(email: string, password: string, ricordami: boolean, idAtteso?: string): Promise<EsitoPassword> {
    const dispositivo = dispositivi.leggi(email)
    const risposta = await authApi.login({ email, password, ...(dispositivo ? { dispositivo } : {}) })
    if (risposta.secondoFattore && risposta.sfida && risposta.scadeIl) {
      // Il server ha chiesto il codice pur avendo ricevuto un dispositivo: non vale più (scaduto o dimenticato).
      if (dispositivo) dispositivi.dimentica(email)
      accessoInCorso = { email, ricordami, idAtteso }
      return { sfida: risposta.sfida, scadeIl: risposta.scadeIl }
    }
    if (risposta.ruolo !== 'PROFESSIONISTA' || !risposta.token) {
      throw new ApiError(403, 'Accesso riservato ai professionisti')
    }
    await concludiAccesso(risposta.token, ricordami, idAtteso)
    return 'fatto'
  }

  function login(email: string, password: string, ricordami: boolean) {
    return avviaAccesso(email, password, ricordami)
  }

  /** Secondo passo del login: il codice (TOTP o di recupero) risponde alla sfida data dalla password. */
  async function confermaCodice(
    sfida: string, codice: CodiceAccesso, ricordaDispositivo: boolean,
  ): Promise<{ codiciRecuperoRimasti?: number }> {
    const corrente = accessoInCorso
    if (!corrente) throw new Error('Nessun accesso in corso')
    const { email, ricordami, idAtteso } = corrente
    const risposta = await authApi.loginCodice({ sfida, ...codice, ricordaDispositivo })
    // Nel frattempo c'è stato un logout (o un nuovo accesso): la risposta non vale più, la sessione non risorge.
    if (accessoInCorso !== corrente) throw new Error('Accesso annullato')
    if (risposta.ruolo !== 'PROFESSIONISTA' || !risposta.token) {
      throw new ApiError(403, 'Accesso riservato ai professionisti')
    }
    if (risposta.dispositivo) dispositivi.salva(email, risposta.dispositivo)
    await concludiAccesso(risposta.token, ricordami, idAtteso)
    if ('codiceRecupero' in codice) avvisoCodiceRecupero.value = { rimasti: risposta.codiciRecuperoRimasti ?? 0 }
    return { codiciRecuperoRimasti: risposta.codiciRecuperoRimasti }
  }

  // Il ripristino parte dalla guardia del router (prima di ogni pagina) e da App.vue: chi arriva mentre è in corso
  // aspetta la stessa richiesta, e un profilo già caricato non si rilegge.
  let ripristinoInCorso: Promise<boolean> | null = null

  function ripristinaSessione(): Promise<boolean> {
    if (!token.value || professionista.value) return Promise.resolve(true)
    ripristinoInCorso ??= (async () => {
      try {
        await caricaProfilo()
      } catch (errore) {
        if (errore instanceof ApiError && errore.status === 401) {
          logout()
        }
        return !eErroreConnessione(errore)
      } finally {
        ripristinoInCorso = null
      }
      return true
    })()
    return ripristinoInCorso
  }

  return {
    token, professionista, sessioneScaduta, dueFattoriDaConfigurare, avvisoCodiceRecupero, chiudiAvvisoCodiceRecupero,
    login, confermaCodice, ripristinaSessione, logout, segnalaSessioneScaduta, riaccedi, riaccediConCodice, sostituisciToken, aggiornaProfilo, segnaDueFattoriAttivo, segnaDueFattoriDisattivo,
  }
})
