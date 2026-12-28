import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { toast } from 'vue-sonner'
import GoogleCalendarSezione from './GoogleCalendarSezione.vue'
import * as api from '@/api/googleCalendar'
import type { StatoGoogleCalendar } from '@/api/googleCalendar'

vi.mock('@/api/googleCalendar')
vi.mock('vue-sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const CHIAVE_LEGAME = 'hexis-google-legame'

function stato(parziale: Partial<StatoGoogleCalendar> = {}): StatoGoogleCalendar {
  return {
    disponibile: true, collegato: true, email: 'dott@gmail.com', stato: 'ATTIVO',
    ultimoInvio: null, ultimaLettura: null, inAttesa: 0, conErrore: 0,
    sospesoDal: null, motivoSospensione: null, dettagli: 'RIDOTTI', dettagliDaAggiornare: 0, dettagliNonRaggiungibili: 0,
    ...parziale,
  }
}

let wrapper: VueWrapper | null = null
let router: Router

async function monta(percorso = '/impostazioni') {
  router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/impostazioni', component: { template: '<div/>' } }] })
  await router.push(percorso)
  await router.isReady()
  wrapper = mount(GoogleCalendarSezione, { attachTo: document.body, global: { plugins: [router] } })
  await flushPromises()
  return wrapper
}

function pulsante(testo: string) {
  return Array.from(document.querySelectorAll('button')).find((b) => b.textContent?.trim() === testo)
}

async function clicca(testo: string) {
  const p = pulsante(testo)
  expect(p, `pulsante "${testo}"`).toBeDefined()
  p?.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }))
  await flushPromises()
}

beforeEach(() => {
  sessionStorage.clear()
  vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato())
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.clearAllMocks()
  vi.unstubAllGlobals()
})

describe('collegamento in due passi', () => {
  it('collega_salvaIlLegamePrimaDelRedirect', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ collegato: false, email: null, stato: null }))
    vi.mocked(api.collegaGoogleCalendar).mockResolvedValue({ url: 'https://accounts.google.com/consenso', legame: 'legame-1' })
    let legameAlRedirect: string | null = 'mai-chiamato'
    let indirizzo = ''
    vi.stubGlobal('location', {
      get href() { return indirizzo },
      set href(valore: string) { indirizzo = valore; legameAlRedirect = sessionStorage.getItem(CHIAVE_LEGAME) },
    })
    await monta()
    await clicca('Collega Google Calendar')
    expect(indirizzo).toBe('https://accounts.google.com/consenso')
    expect(legameAlRedirect).toBe('legame-1')
  })

  it.each([
    ['collegato', 'success', 'Google Calendar collegato.'],
    ['sessione', 'error', 'La sessione è cambiata durante il collegamento. Accedi di nuovo e riprova.'],
    ['permessi', 'error', "Per collegare Google Calendar devi consentire l'accesso al calendario."],
    ['account', 'error', 'Sei già collegato a dott@gmail.com. Per usare un altro account, scollega prima.'],
    ['account-in-uso', 'error', 'Questo account Google è già collegato a un altro profilo Hexis.'],
    ['errore', 'error', 'Collegamento non riuscito, riprova.'],
  ] as const)('rientroConferma_%s_chiamaConfermaCancellaLegameMostraToastTogliQuery', async (esito, tipo, messaggio) => {
    sessionStorage.setItem(CHIAVE_LEGAME, 'legame-1')
    vi.mocked(api.confermaGoogleCalendar).mockResolvedValue({ esito })
    await monta('/impostazioni?google=conferma#ritorno=segreto-1')
    expect(api.confermaGoogleCalendar).toHaveBeenCalledExactlyOnceWith('legame-1', 'segreto-1')
    expect(sessionStorage.getItem(CHIAVE_LEGAME)).toBeNull()
    expect(toast[tipo]).toHaveBeenCalledWith(messaggio)
    expect(router.currentRoute.value.query.google).toBeUndefined()
    expect(router.currentRoute.value.hash).toBe('')
  })

  it('rientroSenzaLegame_erroreSenzaChiamata', async () => {
    await monta('/impostazioni?google=conferma#ritorno=segreto-1')
    expect(api.confermaGoogleCalendar).not.toHaveBeenCalled()
    expect(toast.error).toHaveBeenCalledWith('Collegamento non riuscito, riprova.')
    expect(router.currentRoute.value.query.google).toBeUndefined()
  })

  it('confermaFallita_rileggeLoStatoVero', async () => {
    sessionStorage.setItem(CHIAVE_LEGAME, 'legame-1')
    vi.mocked(api.statoGoogleCalendar).mockResolvedValueOnce(stato({ collegato: false, email: null, stato: null }))
    vi.mocked(api.confermaGoogleCalendar).mockRejectedValue(new Error('tempo scaduto'))
    await monta('/impostazioni?google=conferma#ritorno=segreto-1')
    expect(document.body.textContent).toContain('Collegato a dott@gmail.com')
  })

  it('rientroSenzaSegreto_erroreSenzaChiamata', async () => {
    sessionStorage.setItem(CHIAVE_LEGAME, 'legame-1')
    await monta('/impostazioni?google=conferma')
    expect(api.confermaGoogleCalendar).not.toHaveBeenCalled()
    expect(toast.error).toHaveBeenCalledWith('Collegamento non riuscito, riprova.')
  })

  it('scaduta_riprovaRiavvia', async () => {
    sessionStorage.setItem(CHIAVE_LEGAME, 'legame-1')
    vi.mocked(api.confermaGoogleCalendar).mockResolvedValue({ esito: 'scaduta' })
    vi.mocked(api.collegaGoogleCalendar).mockResolvedValue({ url: 'https://accounts.google.com/consenso', legame: 'legame-2' })
    vi.stubGlobal('location', { href: '' })
    await monta('/impostazioni?google=conferma#ritorno=segreto-1')
    expect(toast.error).toHaveBeenCalledWith(
      'Il collegamento con Google è scaduto prima della conferma. Riprova.',
      expect.objectContaining({ action: expect.objectContaining({ label: 'Riprova' }) }),
    )
    const opzioni = vi.mocked(toast.error).mock.calls[0]![1] as { action: { onClick: () => void } }
    opzioni.action.onClick()
    await flushPromises()
    expect(api.collegaGoogleCalendar).toHaveBeenCalledTimes(1)
    expect(sessionStorage.getItem(CHIAVE_LEGAME)).toBe('legame-2')
  })
})

describe('collegamento sospeso', () => {
  it('sospesoResetPassword_emailInEvidenzaEConfermaChiamaEndpoint', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({
      stato: 'SOSPESO', motivoSospensione: 'RESET_PASSWORD', sospesoDal: '2026-12-10T09:00:00Z', inAttesa: 3,
    }))
    vi.mocked(api.confermaAccountGoogle).mockResolvedValue(undefined)
    await monta()
    const testo = document.body.textContent ?? ''
    expect(testo).toContain("La password è stata reimpostata il")
    expect(testo).toContain("Per sicurezza l'agenda non viene più inviata a Google.")
    expect(testo).toContain('Le modifiche verranno inviate a')
    expect(document.querySelector('[data-test="google-email-destinazione"]')?.textContent).toBe('dott@gmail.com')
    expect(pulsante('Ricollega Google')).toBeUndefined()
    expect(pulsante('Scollega')).toBeDefined()
    await clicca('Conferma e riattiva')
    expect(api.confermaAccountGoogle).toHaveBeenCalledTimes(1)
    expect(api.statoGoogleCalendar).toHaveBeenCalledTimes(2)
  })

  it('sospesoSenzaData_frasiSenzaIlVuoto', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ stato: 'SOSPESO', motivoSospensione: 'RESET_PASSWORD', sospesoDal: null }))
    await monta()
    const avviso = document.querySelector('[data-test="google-sospeso-avviso"]')?.textContent ?? ''
    expect(avviso).toContain("La password è stata reimpostata. Per sicurezza l'agenda non viene più inviata a Google.")
    expect(avviso).not.toContain('il .')
  })

  it('sospesoRevocaSicurezza_soloRicollega', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({
      stato: 'SOSPESO', motivoSospensione: 'REVOCA_SICUREZZA', sospesoDal: '2026-12-10T09:00:00Z',
    }))
    await monta()
    expect(document.body.textContent).toContain('per un controllo di sicurezza. Per riattivarla accedi di nuovo a Google.')
    expect(pulsante('Conferma e riattiva')).toBeUndefined()
    expect(pulsante('Ricollega Google')).toBeDefined()
    expect(pulsante('Scollega')).toBeDefined()
  })
})

describe('riletture', () => {
  beforeEach(() => { vi.useFakeTimers() })
  afterEach(() => { vi.useRealTimers() })

  it('rispostaVecchiaArrivataDopo_nonSostituisceQuellaNuova', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValueOnce(stato({ inAttesa: 1 }))
    await monta()
    let vecchia: (s: StatoGoogleCalendar) => void = () => {}
    vi.mocked(api.statoGoogleCalendar).mockReturnValueOnce(new Promise((r) => { vecchia = r }))
    await vi.advanceTimersByTimeAsync(10_000)
    vi.mocked(api.impostaDettagliGoogle).mockResolvedValue(undefined)
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ dettagli: 'COMPLETI' }))
    ;(document.querySelector('[data-slot="switch"]') as HTMLElement).click()
    await flushPromises()
    vecchia(stato({ inAttesa: 1 }))
    await flushPromises()
    expect(document.querySelector('[data-slot="switch"]')?.getAttribute('aria-checked')).toBe('true')
    expect(document.querySelector('[data-test="google-riga-invio"]')?.textContent).not.toContain('in invio')
  })

  it('puliziaCheNonAvanza_siRileggePiuDiRado', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ dettagliDaAggiornare: 1 }))
    await monta()
    await vi.advanceTimersByTimeAsync(15_000)
    expect(api.statoGoogleCalendar).toHaveBeenCalledTimes(6)
    await vi.advanceTimersByTimeAsync(9_000)
    expect(api.statoGoogleCalendar).toHaveBeenCalledTimes(6)
    await vi.advanceTimersByTimeAsync(1_000)
    expect(api.statoGoogleCalendar).toHaveBeenCalledTimes(7)
  })
})

describe('dettagli su Google', () => {
  it('switchDettagli_mandaPatchEMostraConteggi', async () => {
    vi.mocked(api.impostaDettagliGoogle).mockResolvedValue(undefined)
    await monta()
    expect(document.body.textContent).toContain('Mostra nome del paziente, testo dei promemoria e link del videoconsulto')
    expect(document.body.textContent).toContain('Chi può vedere i dettagli del tuo calendario Google vedrà anche questi dati')
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({
      dettagli: 'COMPLETI', dettagliDaAggiornare: 37, dettagliNonRaggiungibili: 3,
    }))
    const interruttore = document.querySelector('[data-slot="switch"]') as HTMLElement
    expect(interruttore.getAttribute('aria-checked')).toBe('false')
    interruttore.click()
    await flushPromises()
    expect(api.impostaDettagliGoogle).toHaveBeenCalledExactlyOnceWith('COMPLETI')
    const testo = document.body.textContent ?? ''
    expect(testo).toContain('Aggiornamento degli eventi su Google: ancora 37')
    expect(testo).toContain('3 eventi non sono raggiungibili su Google e non sono stati modificati')
  })
})

describe('anteprima di come si vede su Google', () => {
  const anteprima = () => wrapper!.get('[data-test="anteprima-google"]').findAll('li').map((v) => v.text().replace(/^\d\d:\d\d\s*/, ''))
  const GENERICI = ['Visita', 'Videoconsulto', 'Promemoria']

  it('mostra i nomi solo con i dettagli completi, e cambia con l\'interruttore', async () => {
    vi.mocked(api.impostaDettagliGoogle).mockResolvedValue(undefined)
    await monta()
    expect(anteprima()).toEqual(GENERICI)

    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ dettagli: 'COMPLETI' }))
    document.querySelector<HTMLElement>('[data-slot="switch"]')!.click()
    await flushPromises()
    expect(anteprima()).toEqual(['Visita – Luca Bianchi', 'Videoconsulto – Sara Conti', 'Chiamare il commercialista'])
  })

  it('prima di collegare mostra i titoli senza nomi', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ collegato: false, email: null, stato: null, dettagli: null }))
    await monta()
    expect(anteprima()).toEqual(GENERICI)
  })
})

describe('disposizione', () => {
  const scheda = () => wrapper!.get('[data-test="google-calendar-sezione"]').classes()

  it('da non collegato mette il pulsante a destra e la nota sotto il testo', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue(stato({ collegato: false, email: null, stato: null }))
    await monta()
    expect(scheda()).toContain('sm:grid-cols-[minmax(0,1fr)_auto]')
    expect(wrapper!.find('[data-test="google-collega"]').exists()).toBe(true)
    const nota = wrapper!.findAll('p').find((p) => p.text().startsWith('Ti porteremo su Google'))!
    expect(nota.element.parentElement!.textContent).toContain('compaiono nel tuo Google Calendar')
  })

  it('da collegato resta com\'è', async () => {
    await monta()
    expect(scheda()).not.toContain('sm:grid-cols-[minmax(0,1fr)_auto]')
  })
})
