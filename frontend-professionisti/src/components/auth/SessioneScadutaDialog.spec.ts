import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import SessioneScadutaDialog from './SessioneScadutaDialog.vue'
import { useAuthStore } from '@/stores/auth'
import * as authApi from '@/api/auth'
import { ApiError, ErroreRete } from '@/api/client'

vi.mock('@/api/auth')

// Verifica 3 prima del rilascio (28/11/2026), bug S5: a sessione scaduta la password si chiede sopra la pagina,
// senza perdere i dati non salvati.
describe('SessioneScadutaDialog', () => {
  const PROFILO = { id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'anna@studio.it', ruolo: 'PROFESSIONISTA' }

  async function monta() {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/piani-alimentari/:id', component: { template: '<div>Piano</div>' } },
        { path: '/login', name: 'login', component: { template: '<div>Login</div>' } },
      ],
    })
    await router.push('/piani-alimentari/piano1')
    await router.isReady()
    vi.mocked(authApi.login).mockResolvedValue({ token: 'primo', ruolo: 'PROFESSIONISTA' })
    vi.mocked(authApi.me).mockResolvedValue({ ...PROFILO, dueFattoriDisponibile: false, dueFattoriAttivo: false, dueFattoriObbligatorio: false, codiciRecuperoRimasti: 0, dueFattoriAttivoDal: null })
    const auth = useAuthStore()
    await auth.login(PROFILO.email, 'password', true)
    const wrapper = mount(SessioneScadutaDialog, { global: { plugins: [pinia, router] }, attachTo: document.body })
    return { wrapper, auth, router }
  }

  const dialog = () => document.querySelector('[data-test="sessione-scaduta"]')
  const campoPassword = () => document.querySelector<HTMLInputElement>('#sessione-scaduta-password')!
  const accedi = () => document.querySelector<HTMLButtonElement>('[data-test="sessione-scaduta-accedi"]')!

  async function scriviPassword(valore: string) {
    campoPassword().value = valore
    campoPassword().dispatchEvent(new Event('input'))
    await flushPromises()
  }

  beforeEach(() => {
    vi.mocked(authApi.login).mockReset()
    localStorage.clear()
    sessionStorage.clear()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('compare solo quando la sessione scade, con l\'email del professionista', async () => {
    const { auth } = await monta()
    expect(dialog()).toBeNull()

    auth.segnalaSessioneScaduta()
    await flushPromises()

    expect(dialog()).not.toBeNull()
    expect(dialog()!.textContent).toContain('Password di anna@studio.it')
  })

  it('con la password giusta accede di nuovo con la stessa email, si chiude e resta sulla pagina', async () => {
    const { auth, router } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()
    vi.mocked(authApi.login).mockResolvedValue({ token: 'nuovo', ruolo: 'PROFESSIONISTA' })

    await scriviPassword('password')
    accedi().click()
    await flushPromises()

    expect(authApi.login).toHaveBeenCalledWith({ email: 'anna@studio.it', password: 'password' })
    expect(auth.token).toBe('nuovo')
    expect(auth.sessioneScaduta).toBe(false)
    expect(router.currentRoute.value.path).toBe('/piani-alimentari/piano1')
  })

  it('con la password sbagliata resta aperta e lo dice', async () => {
    const { auth } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()
    vi.mocked(authApi.login).mockRejectedValue(new ApiError(401, 'credenziali non valide'))

    await scriviPassword('sbagliata')
    accedi().click()
    await flushPromises()

    expect(dialog()).not.toBeNull()
    expect(document.querySelector('#sessione-scaduta-errore')?.textContent).toBe('Password non corretta.')
  })

  it('senza rete lo dice invece di parlare della password', async () => {
    const { auth } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()
    vi.mocked(authApi.login).mockRejectedValue(new ErroreRete(new TypeError('Failed to fetch')))

    await scriviPassword('password')
    accedi().click()
    await flushPromises()

    expect(document.querySelector('#sessione-scaduta-errore')?.textContent).toBe('Server non raggiungibile. Riprova tra poco.')
  })

  it('senza password non prova ad accedere', async () => {
    const { auth } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()
    vi.mocked(authApi.login).mockClear()

    accedi().click()
    await flushPromises()

    expect(authApi.login).not.toHaveBeenCalled()
    expect(document.querySelector('#sessione-scaduta-errore')?.textContent).toBe('La password è obbligatoria.')
  })

  it('"Esci" porta al login con il ritorno alla pagina', async () => {
    const { auth, router } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()

    document.querySelector<HTMLButtonElement>('[data-test="sessione-scaduta-esci"]')!.click()
    await flushPromises()

    expect(auth.sessioneScaduta).toBe(false)
    expect(auth.professionista).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query.redirect).toBe('/piani-alimentari/piano1')
  })

  // Test 15 (spec §19): il secondo fattore si chiede nella stessa finestra, senza toccare la pagina sotto.
  describe('con il secondo fattore', () => {
    const SFIDA = { secondoFattore: true, sfida: 's1', scadeIl: '2026-12-12T10:05:00Z' }
    const campoCodice = () => document.querySelector<HTMLInputElement>('[data-test="codice-campo"]')!
    const confermaCodice = () => document.querySelector<HTMLButtonElement>('[data-test="codice-conferma"]')!

    async function scrivi(campo: HTMLInputElement, valore: string) {
      campo.value = valore
      campo.dispatchEvent(new Event('input'))
      await flushPromises()
    }

    async function apriConSfida() {
      const m = await monta()
      // La pagina sotto la finestra ha un campo compilato, che non deve andare perso.
      const pagina = document.createElement('input')
      pagina.id = 'campo-pagina'
      pagina.value = 'dieta in corso'
      document.body.appendChild(pagina)
      m.auth.segnalaSessioneScaduta()
      await flushPromises()
      vi.mocked(authApi.login).mockResolvedValue(SFIDA)
      await scriviPassword('password')
      accedi().click()
      await flushPromises()
      return { ...m, pagina }
    }

    it('dopo la password chiede il codice nella stessa finestra; dopo la conferma la pagina è intatta', async () => {
      const { auth, router, pagina } = await apriConSfida()

      expect(dialog()).not.toBeNull()
      expect(campoCodice()).not.toBeNull()
      expect(campoPassword()).toBeNull()
      expect(auth.sessioneScaduta).toBe(true)

      vi.mocked(authApi.loginCodice).mockResolvedValue({ token: 'nuovo', ruolo: 'PROFESSIONISTA' })
      await scrivi(campoCodice(), '123456')
      confermaCodice().click()
      await flushPromises()

      expect(authApi.loginCodice).toHaveBeenCalledWith({ sfida: 's1', codice: '123456', ricordaDispositivo: false })
      expect(auth.sessioneScaduta).toBe(false)
      expect(auth.token).toBe('nuovo')
      expect(pagina.value).toBe('dieta in corso')
      expect(router.currentRoute.value.path).toBe('/piani-alimentari/piano1')
    })

    it('con la sfida scaduta torna alla password e lo dice', async () => {
      await apriConSfida()
      vi.mocked(authApi.loginCodice).mockRejectedValue(
        new ApiError(401, '{"codice":"SFIDA_SCADUTA","message":"Codice scaduto, inserisci di nuovo la password."}', 'SFIDA_SCADUTA'),
      )

      await scrivi(campoCodice(), '123456')
      confermaCodice().click()
      await flushPromises()

      expect(campoCodice()).toBeNull()
      expect(campoPassword()).not.toBeNull()
      expect(document.querySelector('#sessione-scaduta-errore')?.textContent).toBe('Codice scaduto, inserisci di nuovo la password.')
    })

    it('durante la verifica del codice "Esci" è disattivato: un logout non può incrociarsi con la risposta', async () => {
      await apriConSfida()
      vi.mocked(authApi.loginCodice).mockReturnValue(new Promise(() => {}))

      await scrivi(campoCodice(), '123456')
      confermaCodice().click()
      await flushPromises()

      expect(document.querySelector<HTMLButtonElement>('[data-test="sessione-scaduta-esci"]')!.disabled).toBe(true)
    })

    it('"Esci" resta disponibile anche nel passo del codice', async () => {
      const { router } = await apriConSfida()

      document.querySelector<HTMLButtonElement>('[data-test="sessione-scaduta-esci"]')!.click()
      await flushPromises()

      expect(router.currentRoute.value.name).toBe('login')
    })
  })

  // Test 16 (spec §12): ogni causa ha il suo messaggio; "Server non raggiungibile" solo per la rete.
  it('429 dice di riprovare più tardi, senza parlare di server irraggiungibile', async () => {
    const { auth } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()
    vi.mocked(authApi.login).mockRejectedValue(new ApiError(429, '{"status":429,"message":"Troppi tentativi. Riprova tra 15 minuti."}'))

    await scriviPassword('password')
    accedi().click()
    await flushPromises()

    expect(document.querySelector('#sessione-scaduta-errore')?.textContent).toBe('Troppi tentativi. Riprova tra 15 minuti.')
  })

  it('un errore del server (500) non è "password non corretta"', async () => {
    const { auth } = await monta()
    auth.segnalaSessioneScaduta()
    await flushPromises()
    vi.mocked(authApi.login).mockRejectedValue(new ApiError(500, 'boom'))

    await scriviPassword('password')
    accedi().click()
    await flushPromises()

    expect(document.querySelector('#sessione-scaduta-errore')?.textContent).toBe('Server non raggiungibile. Riprova tra poco.')
  })
})
