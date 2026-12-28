import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { toast } from 'vue-sonner'
import CambiaPasswordSezione from './CambiaPasswordSezione.vue'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/api/client'
import * as authApi from '@/api/auth'

vi.mock('@/api/auth')
vi.mock('vue-sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const PROFILO = {
  id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA',
  dueFattoriDisponibile: true, dueFattoriAttivo: false, dueFattoriObbligatorio: false, codiciRecuperoRimasti: 0, dueFattoriAttivoDal: null,
}

enableAutoUnmount(afterEach)

describe('CambiaPasswordSezione', () => {
  async function monta(conDueFattori = false) {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.professionista = { ...PROFILO, dueFattoriAttivo: conDueFattori }
    const w = mount(CambiaPasswordSezione, { global: { plugins: [pinia] }, attachTo: document.body })
    await w.get('[data-test="password-apri"]').trigger('click')
    await flushPromises()
    const scrivi = (nome: string, valore: string) => w.get(`[data-test="pwd-${nome}"]`).setValue(valore)
    async function invia() {
      await w.get('[data-test="password-form"]').trigger('submit')
      await flushPromises()
    }
    async function compila() {
      await scrivi('attuale', 'vecchia123')
      await scrivi('nuova', 'nuova1234')
      await scrivi('conferma', 'nuova1234')
    }
    return { w, auth, scrivi, invia, compila }
  }

  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    sessionStorage.clear()
    vi.mocked(authApi.me).mockResolvedValue(PROFILO)
    vi.mocked(authApi.cambiaPassword).mockResolvedValue({ token: 'nuovo' })
  })

  it('aprendo la form il fuoco va alla password attuale; «Annulla» la chiude e dimentica ciò che era scritto', async () => {
    const { w, scrivi } = await monta()
    expect(document.activeElement?.id).toBe('pwd-attuale')
    await scrivi('attuale', 'segreta')
    await w.get('[data-test="password-annulla"]').trigger('click')
    expect(w.find('[data-test="password-form"]').exists()).toBe(false)

    await w.get('[data-test="password-apri"]').trigger('click')
    expect((w.get('[data-test="pwd-attuale"]').element as HTMLInputElement).value).toBe('')
  })

  it('i campi obbligatori si segnalano all\'invio e l\'errore sparisce appena il valore va bene', async () => {
    const { w, scrivi, invia } = await monta()
    await invia()
    expect(w.text()).toContain('La password attuale è obbligatoria.')
    expect(w.text()).toContain('La nuova password è obbligatoria.')
    expect(w.text()).toContain('Ripeti la nuova password.')

    await scrivi('attuale', 'x')
    await scrivi('nuova', 'corta')
    expect(w.text()).not.toContain('La password attuale è obbligatoria.')
    expect(w.text()).toContain('almeno 8 caratteri')
    await scrivi('conferma', 'nuova1234')
    expect(w.text()).toContain('Le due password non coincidono.')
    // Correggere la nuova password ricontrolla anche la conferma.
    await scrivi('nuova', 'nuova1234')
    expect(w.findAll('[role="alert"]')).toHaveLength(0)
    expect(authApi.cambiaPassword).not.toHaveBeenCalled()
  })

  it('riuscito: usa il token nuovo nello stesso storage, chiude la form e lo dice', async () => {
    localStorage.setItem('hexis-auth-token', 'vecchio')
    const { w, auth, compila, invia } = await monta()
    expect(w.find('[data-test="pwd-codice"]').exists()).toBe(false)
    await compila()
    await invia()

    expect(authApi.cambiaPassword).toHaveBeenCalledWith({ passwordAttuale: 'vecchia123', nuovaPassword: 'nuova1234' })
    expect(auth.token).toBe('nuovo')
    expect(localStorage.getItem('hexis-auth-token')).toBe('nuovo')
    expect(w.find('[data-test="password-form"]').exists()).toBe(false)
    expect(toast.success).toHaveBeenCalledWith('Password cambiata. Gli altri dispositivi sono stati scollegati.')
  })

  it('un 422 mostra il motivo del server e lascia la form com\'è, finché non si corregge', async () => {
    vi.mocked(authApi.cambiaPassword).mockRejectedValue(new ApiError(422, '{"message":"La password attuale non è corretta."}'))
    const { w, auth, compila, scrivi, invia } = await monta()
    await compila()
    await invia()

    expect(w.get('[data-test="password-errore"]').text()).toBe('La password attuale non è corretta.')
    expect((w.get('[data-test="pwd-nuova"]').element as HTMLInputElement).value).toBe('nuova1234')
    expect(auth.sessioneScaduta).toBe(false)
    await scrivi('attuale', 'altra')
    expect(w.find('[data-test="password-errore"]').exists()).toBe(false)
  })

  it('durante il salvataggio un secondo invio non parte', async () => {
    vi.mocked(authApi.cambiaPassword).mockReturnValue(new Promise(() => {}))
    const { w, compila, invia } = await monta()
    await compila()
    await invia()
    await invia()
    expect(authApi.cambiaPassword).toHaveBeenCalledTimes(1)
    expect(w.get('[data-test="password-salva"]').attributes('disabled')).toBeDefined()
  })

  it('con il secondo fattore chiede il codice dell\'app e lo manda senza spazi', async () => {
    const { w, compila, scrivi, invia } = await monta(true)
    await compila()
    await scrivi('codice', '12')
    await invia()
    expect(w.text()).toContain('Il codice ha 6 cifre.')
    await scrivi('codice', '123 456')
    await invia()
    expect(authApi.cambiaPassword).toHaveBeenCalledExactlyOnceWith({ passwordAttuale: 'vecchia123', nuovaPassword: 'nuova1234', codice: '123456' })
  })

  it('con un codice di recupero manda solo quello', async () => {
    const { w, compila, scrivi, invia } = await monta(true)
    await compila()
    await w.get('[data-test="pwd-modo"]').trigger('click')
    await scrivi('codice', 'AAAA-BBBB-CCCC-DDDD')
    await invia()
    expect(authApi.cambiaPassword).toHaveBeenCalledExactlyOnceWith({
      passwordAttuale: 'vecchia123', nuovaPassword: 'nuova1234', codiceRecupero: 'AAAABBBBCCCCDDDD',
    })
  })
})
