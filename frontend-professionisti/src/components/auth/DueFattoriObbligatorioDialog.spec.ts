import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import DueFattoriObbligatorioDialog from './DueFattoriObbligatorioDialog.vue'
import { useAuthStore } from '@/stores/auth'
import { registraUscita } from '@/composables/useEsci'
import * as api from '@/api/dueFattori'
import * as authApi from '@/api/auth'

vi.mock('@/api/dueFattori')
vi.mock('@/api/auth')
vi.mock('@/utils/push', () => ({ disattivaPush: vi.fn(async () => {}) }))
vi.mock('qrcode', () => ({ default: { toDataURL: vi.fn(async () => 'data:image/png;base64,AAA') } }))

// Test 17 (spec §11): il 403 DUE_FATTORI_DA_CONFIGURARE durante il lavoro apre la finestra sopra la pagina.
describe('DueFattoriObbligatorioDialog', () => {
  const finestra = () => document.querySelector('[data-test="due-fattori-obbligatorio"]')
  const el = <T extends HTMLElement>(nome: string) => document.querySelector<T>(`[data-test="${nome}"]`)!
  const scrivi = async (nome: string, valore: string) => {
    const campo = el<HTMLInputElement>(nome)
    campo.value = valore
    campo.dispatchEvent(new Event('input', { bubbles: true }))
    await flushPromises()
  }

  async function monta() {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { template: '<div/>' } }, { path: '/pazienti', component: { template: '<div/>' } }, { path: '/login', name: 'login', component: { template: '<div/>' } }] })
    registraUscita(router)
    await router.push('/pazienti')
    await router.isReady()
    // La pagina con dati non salvati, e la finestra sopra di essa.
    const pagina = defineComponent({
      setup() {
        const nota = ref('bozza non salvata')
        return () => h('div', [h('input', { 'data-test': 'pagina-nota', value: nota.value }), h(DueFattoriObbligatorioDialog)])
      },
    })
    const wrapper = mount(pagina, { global: { plugins: [pinia, router] }, attachTo: document.body })
    return { wrapper, auth: useAuthStore(), router }
  }

  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    sessionStorage.clear()
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', dueFattoriDisponibile: true, dueFattoriAttivo: true, dueFattoriObbligatorio: true, codiciRecuperoRimasti: 10, dueFattoriAttivoDal: null })
  })
  afterEach(() => { document.body.innerHTML = '' })

  it('non compare finché il server non chiede la configurazione', async () => {
    await monta()
    expect(finestra()).toBeNull()
  })

  it('nella pagina /configura-accesso non si apre: un 403 in ritardo non duplica l\'attivazione', async () => {
    const { auth, router } = await monta()
    router.addRoute({ path: '/configura-accesso', name: 'configura-accesso', component: { template: '<div/>' } })
    await router.push('/configura-accesso')
    auth.token = 'abc'
    auth.dueFattoriDaConfigurare = true
    await flushPromises()
    expect(finestra()).toBeNull()
  })

  it('apre senza navigare, attiva sul posto, sostituisce il token e si chiude dopo "Fatto"', async () => {
    const { auth, router } = await monta()
    auth.token = 'vecchio'
    localStorage.setItem('hexis-auth-token', 'vecchio')

    auth.dueFattoriDaConfigurare = true
    await flushPromises()
    expect(finestra()).not.toBeNull()
    expect(router.currentRoute.value.path).toBe('/pazienti')
    expect(el<HTMLInputElement>('pagina-nota').value).toBe('bozza non salvata')
    expect(finestra()!.textContent).not.toContain('Annulla')

    vi.mocked(api.avviaAttivazione).mockResolvedValue({ segreto: 'ABCDEFGHIJKLMNOP', uri: 'otpauth://totp/x' })
    await scrivi('att-password', 'segreta')
    el('att-form-password').dispatchEvent(new Event('submit', { cancelable: true }))
    await flushPromises()

    vi.mocked(api.confermaAttivazione).mockResolvedValue({ token: 'nuovo', codiciRecupero: ['AAAA-BBBB-CCCC-DDDD'] })
    await scrivi('att-codice', '123456')
    el('att-form-codice').dispatchEvent(new Event('submit', { cancelable: true }))
    await flushPromises()

    // Token già sostituito, ma la finestra resta finché i codici non sono salvati.
    expect(auth.token).toBe('nuovo')
    expect(localStorage.getItem('hexis-auth-token')).toBe('nuovo')
    expect(finestra()).not.toBeNull()
    expect(finestra()!.textContent).toContain('AAAA-BBBB-CCCC-DDDD')

    el('att-salvati').click()
    await flushPromises()
    el('att-fatto').click()
    await flushPromises()

    expect(finestra()).toBeNull()
    expect(router.currentRoute.value.path).toBe('/pazienti')
    expect(el<HTMLInputElement>('pagina-nota').value).toBe('bozza non salvata')
  })

  it('a sessione scaduta la finestra si nasconde; dopo il riaccesso, se l\'obbligo resta, ricompare', async () => {
    const { auth } = await monta()
    auth.token = 'vecchio'
    auth.dueFattoriDaConfigurare = true
    await flushPromises()
    expect(finestra()).not.toBeNull()

    auth.segnalaSessioneScaduta()
    await flushPromises()
    expect(auth.sessioneScaduta).toBe(true)
    expect(finestra()).toBeNull()

    auth.sessioneScaduta = false
    auth.token = 'nuovo'
    await flushPromises()
    expect(finestra()).not.toBeNull()
  })

  it('"Esci" fa il logout e porta al login', async () => {
    const { auth, router } = await monta()
    auth.token = 'vecchio'
    auth.dueFattoriDaConfigurare = true
    await flushPromises()

    el('due-fattori-esci').click()
    await flushPromises()

    expect(auth.token).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
    expect(finestra()).toBeNull()
  })

  it('"Esci" passa dalla guardia di navigazione; se l\'utente resta, la sessione e la finestra restano', async () => {
    const { auth, router } = await monta()
    const tentativi: string[] = []
    // Come useConfermaUscita: blocca la navigazione e chiede conferma.
    router.beforeEach((to) => { tentativi.push(String(to.name)); return false })
    auth.token = 'vecchio'
    auth.dueFattoriDaConfigurare = true
    await flushPromises()

    el('due-fattori-esci').click()
    await flushPromises()

    expect(tentativi).toEqual(['login'])
    expect(router.currentRoute.value.path).toBe('/pazienti')
    expect(auth.token).toBe('vecchio')
    expect(finestra()).not.toBeNull()
  })

  it('"Esci" confermato dalla pagina: il logout avviene quando si arriva al login', async () => {
    const { auth, router } = await monta()
    let consenti = false
    let rinviata = ''
    router.beforeEach((to) => {
      if (consenti) return true
      rinviata = to.fullPath
      return false
    })
    auth.token = 'vecchio'
    auth.dueFattoriDaConfigurare = true
    await flushPromises()

    el('due-fattori-esci').click()
    await flushPromises()
    expect(auth.token).toBe('vecchio')

    // "Esci senza salvare" della pagina: riesegue la navigazione bloccata.
    consenti = true
    await router.push(rinviata)
    await flushPromises()

    expect(auth.token).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query.esci).toBeUndefined()
    expect(finestra()).toBeNull()
  })

})
