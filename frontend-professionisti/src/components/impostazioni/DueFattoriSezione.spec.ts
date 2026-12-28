import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import AttivazioneDueFattori from './AttivazioneDueFattori.vue'
import DueFattoriSezione from './DueFattoriSezione.vue'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/api/client'
import * as api from '@/api/dueFattori'
import * as authApi from '@/api/auth'
import { toast } from 'vue-sonner'

vi.mock('@/api/dueFattori')
vi.mock('@/api/auth')
vi.mock('vue-sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))
vi.mock('qrcode', () => ({ default: { toDataURL: vi.fn(async () => 'data:image/png;base64,AAA') } }))

const base = { dueFattoriDisponibile: true, dueFattoriAttivo: true, dueFattoriObbligatorio: false, codiciRecuperoRimasti: 8, dueFattoriAttivoDal: '2026-12-01T09:00:00Z' }

describe('DueFattoriSezione', () => {
  async function monta(profilo: Record<string, unknown>) {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createRouter({ history: createMemoryHistory(), routes: [
      { path: '/impostazioni', name: 'impostazioni', component: { template: '<div/>' } },
      { path: '/agenda', name: 'agenda', component: { template: '<div/>' } },
    ] })
    await router.push('/impostazioni')
    await router.isReady()
    const auth = useAuthStore()
    auth.professionista = { id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...profilo }
    const wrapper = mount(DueFattoriSezione, { global: { plugins: [pinia, router] }, attachTo: document.body })
    return { wrapper, auth, router }
  }
  const el = <T extends HTMLElement>(nome: string) => document.querySelector<T>(`[data-test="${nome}"]`)!
  const dentro = (nome: string) => document.querySelector(`[data-test="${nome}"]`)
  async function scrivi(nome: string, valore: string) {
    const campo = el<HTMLInputElement>(nome)
    campo.value = valore
    campo.dispatchEvent(new Event('input', { bubbles: true }))
    await flushPromises()
  }
  async function invia(dialogo: string) {
    dentro(dialogo)!.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }))
    await flushPromises()
  }
  const errore = () => el('due-fattori-errore')?.textContent ?? dentro('dialogo-errore')?.textContent

  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...base, codiciRecuperoRimasti: 10 })
  })
  afterEach(() => { document.body.innerHTML = '' })

  it('è nascosta se la funzione non è disponibile', async () => {
    const { wrapper } = await monta({ ...base, dueFattoriDisponibile: false })
    expect(wrapper.find('[data-test="due-fattori-sezione"]').exists()).toBe(false)
  })

  it('da disattivo propone di attivare', async () => {
    const { wrapper } = await monta({ ...base, dueFattoriAttivo: false })
    expect(wrapper.find('[data-test="due-fattori-attiva"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="due-fattori-attivo"]').exists()).toBe(false)
  })

  it('da attivo mostra la data, i codici rimasti e le azioni; nessun avviso con più di 3 codici', async () => {
    const { wrapper } = await monta(base)
    expect(wrapper.get('[data-test="due-fattori-dal"]').text()).toBe('Attivo dal 1 dicembre 2026')
    expect(wrapper.get('[data-test="due-fattori-rimasti"]').text()).toBe('Ti restano 8 codici di recupero.')
    expect(wrapper.find('[data-test="due-fattori-pochi-codici"]').exists()).toBe(false)
    for (const t of ['rigenera', 'dimentica', 'disattiva']) expect(wrapper.find(`[data-test="due-fattori-${t}"]`).exists()).toBe(true)
  })

  it('con 3 codici o meno compare l\'avviso', async () => {
    const { wrapper } = await monta({ ...base, codiciRecuperoRimasti: 3 })
    expect(wrapper.find('[data-test="due-fattori-pochi-codici"]').exists()).toBe(true)
  })

  it('con l\'obbligo il pulsante è "Riconfigura", non "Disattiva"', async () => {
    const { wrapper } = await monta({ ...base, dueFattoriObbligatorio: true })
    const b = wrapper.get('[data-test="due-fattori-disattiva"]')
    expect(b.text()).toBe('Riconfigura')
  })

  describe('riconfigura (con l\'obbligo)', () => {
    const obbligo = { ...base, dueFattoriObbligatorio: true }
    async function apri() {
      const m = await monta(obbligo)
      await m.router.push('/impostazioni')
      m.router.addRoute({ path: '/configura-accesso', name: 'configura-accesso', component: { template: '<div/>' } })
      m.wrapper.get('[data-test="due-fattori-disattiva"]').element.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await flushPromises()
      return m
    }

    it('il dialogo ha il testo dedicato e parte dal codice di recupero', async () => {
      await apri()
      const d = dentro('due-fattori-dialogo-disattiva')!
      expect(d.textContent).toContain('Riconfigurare l\'accesso a due fattori?')
      expect(d.textContent).toContain('Serve se hai perso il telefono o cambi app. La configurazione attuale e i codici di recupero smettono di valere e gli altri dispositivi vengono scollegati; subito dopo colleghi la nuova app.')
      expect(el('dis-conferma').textContent).toContain('Riconfigura')
      expect(el('dis-conferma').className).toContain('bg-primary')
      expect(el('dis-modo').textContent).toContain('Usa il codice dell\'app')
    })

    it('al successo rilegge il profilo, niente toast e va a /configura-accesso', async () => {
      const { router } = await apri()
      const auth0 = useAuthStore()
      const tokenSpy = vi.spyOn(auth0, 'sostituisciToken')
      const pushSpy = vi.spyOn(router, 'push')
      vi.mocked(api.disattiva).mockResolvedValue({ token: 'nuovo-token' })
      await scrivi('dis-password', 'segreta')
      await scrivi('dis-codice', 'abcd-efgh-jkmn-pqrs')
      await invia('due-fattori-dialogo-disattiva')

      expect(api.disattiva).toHaveBeenCalledWith({ password: 'segreta', codiceRecupero: 'abcdefghjkmnpqrs' })
      expect(useAuthStore().token).toBe('nuovo-token')
      // Ordine: token sostituito, poi navigazione, poi rilettura del profilo (in background).
      const ordineToken = tokenSpy.mock.invocationCallOrder[0]!
      const ordinePush = pushSpy.mock.invocationCallOrder[0]!
      const ordineMe = vi.mocked(authApi.me).mock.invocationCallOrder[0]!
      expect(ordineToken).toBeLessThan(ordinePush)
      expect(ordinePush).toBeLessThan(ordineMe)
      expect(authApi.me).toHaveBeenCalled()
      expect(toast.success).not.toHaveBeenCalled()
      expect(router.currentRoute.value.path).toBe('/configura-accesso')
    })

    it('422 (password o codice errati): dialogo aperto, token intatto, nessuna navigazione', async () => {
      const { router, auth } = await apri()
      auth.token = 'vecchio'
      vi.mocked(api.disattiva).mockRejectedValue(new ApiError(422, ''))
      await scrivi('dis-password', 'sbagliata')
      await scrivi('dis-codice', 'abcdefghjkmnpqrs')
      await invia('due-fattori-dialogo-disattiva')

      expect(dentro('due-fattori-dialogo-disattiva')).not.toBeNull()
      expect(errore()).toBe('La password o il codice non sono corretti.')
      expect(auth.token).toBe('vecchio')
      expect(auth.professionista?.dueFattoriAttivo).toBe(true)
      expect(router.currentRoute.value.path).toBe('/impostazioni')
    })

    it('se la rilettura del profilo fallisce segna comunque il 2FA spento e va a /configura-accesso', async () => {
      const { router, auth } = await apri()
      vi.mocked(api.disattiva).mockResolvedValue({ token: 'nuovo-token' })
      vi.mocked(authApi.me).mockRejectedValue(new Error('rete'))
      await scrivi('dis-password', 'segreta')
      await scrivi('dis-codice', 'abcdefghjkmnpqrs')
      await invia('due-fattori-dialogo-disattiva')

      expect(auth.professionista?.dueFattoriAttivo).toBe(false)
      expect(router.currentRoute.value.path).toBe('/configura-accesso')
    })
  })

  describe('rigenera i codici', () => {
    async function apri() {
      const m = await monta(base)
      m.wrapper.get('[data-test="due-fattori-rigenera"]').element.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await flushPromises()
      return m
    }

    it('con il codice dell\'app mostra i nuovi codici, rilegge il profilo e chiude solo dopo "Fatto"', async () => {
      const { auth } = await apri()
      vi.mocked(api.rigeneraCodiciRecupero).mockResolvedValue({ codiciRecupero: ['AAAA-BBBB-CCCC-DDDD'] })

      await scrivi('rig-codice', '123 456')
      await invia('due-fattori-dialogo-rigenera')

      expect(api.rigeneraCodiciRecupero).toHaveBeenCalledWith('123456')
      expect(dentro('att-codici')!.textContent).toContain('AAAA-BBBB-CCCC-DDDD')
      expect(authApi.me).toHaveBeenCalled()
      expect(auth.professionista?.codiciRecuperoRimasti).toBe(10)

      // Esc non chiude finché i codici non sono salvati.
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
      await flushPromises()
      expect(dentro('due-fattori-dialogo-rigenera')).not.toBeNull()

      el('att-salvati').click()
      await flushPromises()
      el('att-fatto').click()
      await flushPromises()
      expect(dentro('due-fattori-dialogo-rigenera')).toBeNull()
    })

    it('senza codice o con un codice incompleto non chiama l\'API', async () => {
      await apri()
      await invia('due-fattori-dialogo-rigenera')
      expect(errore()).toBe('Il codice è obbligatorio.')
      await scrivi('rig-codice', '12')
      await invia('due-fattori-dialogo-rigenera')
      expect(errore()).toBe('Il codice ha 6 cifre.')
      expect(api.rigeneraCodiciRecupero).not.toHaveBeenCalled()
    })

    it.each([
      [422, '', 'Il codice non è corretto.'],
      [429, '{"message":"Troppi tentativi. Riprova tra 7 minuti."}', 'Troppi tentativi. Riprova tra 7 minuti.'],
      [409, '', 'Non è possibile verificare il codice: contatta l\'assistenza.'],
      [404, '', 'L\'accesso a due fattori non è disponibile.'],
    ])('errore %i: messaggio dedicato, i codici non cambiano', async (stato, corpo, atteso) => {
      await apri()
      vi.mocked(api.rigeneraCodiciRecupero).mockRejectedValue(new ApiError(stato, corpo))
      await scrivi('rig-codice', '123456')
      await invia('due-fattori-dialogo-rigenera')
      expect(errore()).toBe(atteso)
      expect(dentro('att-codici')).toBeNull()
    })
  })

  describe('dimentica i dispositivi', () => {
    async function apri() {
      const m = await monta(base)
      m.wrapper.get('[data-test="due-fattori-dimentica"]').element.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await flushPromises()
      return m
    }

    it('conferma, chiama l\'API e chiude', async () => {
      await apri()
      vi.mocked(api.dimenticaDispositivi).mockResolvedValue(undefined)
      el('dimentica-conferma').click()
      await flushPromises()
      expect(api.dimenticaDispositivi).toHaveBeenCalledTimes(1)
      expect(dentro('due-fattori-dialogo-dimentica')).toBeNull()
    })

    it('se fallisce resta aperto col messaggio (429 dal server)', async () => {
      await apri()
      vi.mocked(api.dimenticaDispositivi).mockRejectedValue(new ApiError(429, '{"message":"Troppi tentativi. Riprova tra 2 minuti."}'))
      el('dimentica-conferma').click()
      await flushPromises()
      expect(dentro('due-fattori-dialogo-dimentica')).not.toBeNull()
      expect(errore()).toBe('Troppi tentativi. Riprova tra 2 minuti.')
    })
  })

  describe('disattiva', () => {
    async function apri() {
      const m = await monta(base)
      m.wrapper.get('[data-test="due-fattori-disattiva"]').element.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await flushPromises()
      return m
    }

    it('con password e codice dell\'app disattiva, rilegge il profilo e chiude', async () => {
      await apri()
      vi.mocked(api.disattiva).mockResolvedValue(undefined)
      await scrivi('dis-password', 'segreta')
      await scrivi('dis-codice', '123 456')
      await invia('due-fattori-dialogo-disattiva')

      expect(api.disattiva).toHaveBeenCalledWith({ password: 'segreta', codice: '123456' })
      expect(authApi.me).toHaveBeenCalled()
      expect(dentro('due-fattori-dialogo-disattiva')).toBeNull()
    })

    it('con un codice di recupero lo manda come codiceRecupero', async () => {
      await apri()
      vi.mocked(api.disattiva).mockResolvedValue(undefined)
      el('dis-modo').click()
      await flushPromises()
      await scrivi('dis-password', 'segreta')
      await scrivi('dis-codice', 'abcd-efgh-jkmn-pqrs')
      await invia('due-fattori-dialogo-disattiva')
      expect(api.disattiva).toHaveBeenCalledWith({ password: 'segreta', codiceRecupero: 'abcdefghjkmnpqrs' })
    })

    it('password e codice obbligatori: errore live e nessuna chiamata', async () => {
      await apri()
      await invia('due-fattori-dialogo-disattiva')
      expect(dentro('due-fattori-dialogo-disattiva')!.textContent).toContain('La password è obbligatoria.')
      expect(dentro('due-fattori-dialogo-disattiva')!.textContent).toContain('Il codice è obbligatorio.')
      await scrivi('dis-password', 'x')
      expect(dentro('due-fattori-dialogo-disattiva')!.textContent).not.toContain('La password è obbligatoria.')
      expect(api.disattiva).not.toHaveBeenCalled()
    })

    it.each([
      [422, '', 'La password o il codice non sono corretti.'],
      [429, '{"message":"Troppi tentativi. Riprova tra 15 minuti."}', 'Troppi tentativi. Riprova tra 15 minuti.'],
      [409, '', 'Non è possibile verificare il codice: contatta l\'assistenza.'],
      [404, '', 'L\'accesso a due fattori non è disponibile.'],
    ])('errore %i: messaggio dedicato e finestra aperta', async (stato, corpo, atteso) => {
      await apri()
      vi.mocked(api.disattiva).mockRejectedValue(new ApiError(stato, corpo))
      await scrivi('dis-password', 'segreta')
      await scrivi('dis-codice', '123456')
      await invia('due-fattori-dialogo-disattiva')
      expect(errore()).toBe(atteso)
      expect(dentro('due-fattori-dialogo-disattiva')).not.toBeNull()
    })
  })

  describe('fuoco', () => {
    const conFuoco = () => document.activeElement?.getAttribute('data-test') ?? document.activeElement?.textContent

    it('annullata l\'attivazione torna al pulsante di partenza', async () => {
      const { wrapper } = await monta({ ...base, dueFattoriAttivo: false })
      await wrapper.get('[data-test="due-fattori-attiva"]').trigger('click')
      await flushPromises()
      expect(conFuoco()).toBe('att-password')
      el('att-annulla').click()
      await flushPromises()
      expect(conFuoco()).toBe('due-fattori-attiva')
    })

    it('completata l\'attivazione va al titolo della sezione', async () => {
      const { wrapper } = await monta({ ...base, dueFattoriAttivo: false })
      await wrapper.get('[data-test="due-fattori-attiva"]').trigger('click')
      wrapper.getComponent(AttivazioneDueFattori).vm.$emit('attivato')
      await flushPromises()
      expect(conFuoco()).toBe('Accesso a due fattori')
    })

    it('la disattivazione parte dalla password e finisce sul titolo, perché il suo pulsante non c\'è più', async () => {
      const { wrapper } = await monta(base)
      vi.mocked(api.disattiva).mockResolvedValue(undefined)
      vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...base, dueFattoriAttivo: false })
      const pulsante = wrapper.get<HTMLElement>('[data-test="due-fattori-disattiva"]').element
      pulsante.focus()
      pulsante.click()
      await vi.waitFor(() => expect(conFuoco()).toBe('dis-password'))
      await scrivi('dis-password', 'segreta')
      await scrivi('dis-codice', '123456')
      await invia('due-fattori-dialogo-disattiva')
      await vi.waitFor(() => expect(conFuoco()).toBe('Accesso a due fattori'))
    })

    it('«Indietro» chiude la finestra senza chiamare il server', async () => {
      const { wrapper } = await monta(base)
      await wrapper.get('[data-test="due-fattori-disattiva"]').trigger('click')
      await flushPromises()
      Array.from(dentro('due-fattori-dialogo-disattiva')!.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Indietro')!.click()
      await flushPromises()
      expect(dentro('due-fattori-dialogo-disattiva')).toBeNull()
      expect(api.disattiva).not.toHaveBeenCalled()
    })
  })

  describe('attivazione dalle Impostazioni', () => {
    it('sul passo dei codici chiede conferma prima di lasciare la pagina; senza modifiche non chiede nulla', async () => {
      const { wrapper, router } = await monta({ ...base, dueFattoriAttivo: false })
      // Prima dell'attivazione si esce liberamente.
      await router.push('/agenda')
      expect(router.currentRoute.value.name).toBe('agenda')
      await router.push('/impostazioni')

      await wrapper.get('[data-test="due-fattori-attiva"]').trigger('click')
      vi.mocked(api.avviaAttivazione).mockResolvedValue({ segreto: 'ABCDEFGHIJKLMNOP', uri: 'otpauth://totp/x' })
      await scrivi('att-password', 'segreta')
      await invia('attivazione-due-fattori')
      vi.mocked(api.confermaAttivazione).mockResolvedValue({ token: 'nuovo', codiciRecupero: ['AAAA-BBBB-CCCC-DDDD'] })
      await scrivi('att-codice', '123456')
      await invia('attivazione-due-fattori')
      expect(dentro('att-codici')).not.toBeNull()

      await router.push('/agenda')
      await flushPromises()
      expect(router.currentRoute.value.name).toBe('impostazioni')
      expect(dentro('due-fattori-conferma-uscita')).not.toBeNull()

      el('due-fattori-esci-senza-salvare').click()
      await flushPromises()
      expect(router.currentRoute.value.name).toBe('agenda')
    })
  })
})

describe('DueFattoriSezione, disposizione', () => {
  it('mette l\'azione a destra del testo solo quando non è attivo', async () => {
    for (const [dueFattoriAttivo, aDestra] of [[false, true], [true, false]] as const) {
      const pinia = createPinia()
      setActivePinia(pinia)
      useAuthStore().professionista = { id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...base, dueFattoriAttivo }
      const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { template: '<div/>' } }] })
      await router.push('/')
      const wrapper = mount(DueFattoriSezione, { global: { plugins: [pinia, router] } })
      expect(wrapper.get('[data-test="due-fattori-sezione"]').classes().includes('sm:grid-cols-[minmax(0,1fr)_auto]')).toBe(aDestra)
      wrapper.unmount()
    }
  })
})
