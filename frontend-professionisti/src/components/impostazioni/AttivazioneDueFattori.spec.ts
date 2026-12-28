import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import AttivazioneDueFattori from './AttivazioneDueFattori.vue'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/api/client'
import * as api from '@/api/dueFattori'
import * as authApi from '@/api/auth'

vi.mock('@/api/dueFattori')
vi.mock('@/api/auth')
vi.mock('qrcode', () => ({ default: { toDataURL: vi.fn(async (uri: string) => `data:image/png;base64,${btoa(uri)}`) } }))

const CODICI = ['AAAA-BBBB-CCCC-DDDD', 'EEEE-FFFF-GGGG-HHHH']

describe('AttivazioneDueFattori', () => {
  let wrapper: ReturnType<typeof monta>

  function monta(obbligatoria = false) {
    const pinia = createPinia()
    setActivePinia(pinia)
    return mount(AttivazioneDueFattori, { props: { obbligatoria }, global: { plugins: [pinia] }, attachTo: document.body })
  }
  const trova = (nome: string) => wrapper.find(`[data-test="${nome}"]`)

  async function passaAlQr() {
    vi.mocked(api.avviaAttivazione).mockResolvedValue({ segreto: 'ABCD EFGH IJKL MNOP', uri: 'otpauth://totp/Hexis:a?secret=ABCDEFGHIJKLMNOP' })
    await trova('att-password').setValue('segreta')
    await trova('att-form-password').trigger('submit')
    await flushPromises()
  }

  async function passaAiCodici() {
    await passaAlQr()
    vi.mocked(api.confermaAttivazione).mockResolvedValue({ token: 'nuovo', codiciRecupero: CODICI })
    await trova('att-codice').setValue('123 456')
    await trova('att-form-codice').trigger('submit')
    await flushPromises()
  }

  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    sessionStorage.clear()
    document.body.innerHTML = ''
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', dueFattoriDisponibile: true, dueFattoriAttivo: true, dueFattoriObbligatorio: false, codiciRecuperoRimasti: 10, dueFattoriAttivoDal: null })
  })

  it('senza password non chiama l\'API e l\'errore sparisce appena si scrive', async () => {
    wrapper = monta()
    await trova('att-form-password').trigger('submit')
    expect(trova('att-errore').text()).toBe('La password è obbligatoria.')
    expect(api.avviaAttivazione).not.toHaveBeenCalled()

    await trova('att-password').setValue('x')
    expect(trova('att-errore').exists()).toBe(false)
  })

  it('con la password giusta mostra il QR (generato in locale) e il segreto a gruppi di 4', async () => {
    wrapper = monta()
    await passaAlQr()

    expect(api.avviaAttivazione).toHaveBeenCalledWith('segreta')
    expect(trova('att-qr').attributes('src')).toContain('data:image/png')
    expect(trova('att-segreto').text()).toBe('ABCD EFGH IJKL MNOP')
    expect(trova('att-codice').attributes('type')).not.toBe('number')
    expect(trova('att-codice').attributes('inputmode')).toBe('numeric')
  })

  it('password sbagliata (422) e troppi tentativi (429) restano sul passo della password', async () => {
    wrapper = monta()
    vi.mocked(api.avviaAttivazione).mockRejectedValueOnce(new ApiError(422, '{"message":"x"}'))
    await trova('att-password').setValue('no')
    await trova('att-form-password').trigger('submit')
    await flushPromises()
    expect(trova('att-errore').text()).toBe('Password non corretta.')

    vi.mocked(api.avviaAttivazione).mockRejectedValueOnce(new ApiError(429, '{"message":"Troppi tentativi. Riprova tra 7 minuti."}'))
    await trova('att-form-password').trigger('submit')
    await flushPromises()
    expect(trova('att-errore').text()).toBe('Troppi tentativi. Riprova tra 7 minuti.')
  })

  it('codice sbagliato (422): errore, si resta sul codice; formato non valido: nessuna chiamata', async () => {
    wrapper = monta()
    await passaAlQr()
    await trova('att-codice').setValue('12')
    await trova('att-form-codice').trigger('submit')
    expect(trova('att-errore').text()).toBe('Il codice ha 6 cifre.')
    expect(api.confermaAttivazione).not.toHaveBeenCalled()
    await trova('att-codice').setValue('123456')
    expect(trova('att-errore').exists()).toBe(false)

    vi.mocked(api.confermaAttivazione).mockRejectedValueOnce(new ApiError(422, ''))
    await trova('att-form-codice').trigger('submit')
    await flushPromises()
    expect(trova('att-errore').text()).toBe('Il codice non è corretto.')
    expect(trova('att-form-codice').exists()).toBe(true)
  })

  it('attivazione scaduta (410): si riparte dalla password col messaggio', async () => {
    wrapper = monta()
    await passaAlQr()
    vi.mocked(api.confermaAttivazione).mockRejectedValueOnce(new ApiError(410, ''))
    await trova('att-codice').setValue('123456')
    await trova('att-form-codice').trigger('submit')
    await flushPromises()

    expect(trova('att-form-password').exists()).toBe(true)
    expect(trova('att-avviso').text()).toBe('Codice scaduto, inserisci di nuovo la password.')
  })

  it('confermato il codice sostituisce il token e mostra i codici di recupero', async () => {
    wrapper = monta()
    await passaAiCodici()

    expect(api.confermaAttivazione).toHaveBeenCalledWith('123456')
    expect(useAuthStore().token).toBe('nuovo')
    expect(trova('att-codici').text()).toContain('AAAA-BBBB-CCCC-DDDD')
    expect(wrapper.emitted('attivato')).toBeUndefined()
  })

  it('"Fatto" è disabilitato finché non si spunta "Li ho salvati"; poi rilegge il profilo ed emette attivato', async () => {
    wrapper = monta()
    await passaAiCodici()

    expect(trova('att-fatto').attributes('disabled')).toBeDefined()
    await trova('att-salvati').trigger('click')
    expect(trova('att-fatto').attributes('disabled')).toBeUndefined()

    await trova('att-fatto').trigger('click')
    await flushPromises()
    expect(authApi.me).toHaveBeenCalled()
    expect(wrapper.emitted('attivato')).toHaveLength(1)
  })

  it('confermato il codice il profilo locale è subito attivo, anche se la rilettura del profilo fallisce', async () => {
    wrapper = monta(true)
    const auth = useAuthStore()
    auth.professionista = { id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', dueFattoriDisponibile: true, dueFattoriAttivo: false, dueFattoriObbligatorio: true, codiciRecuperoRimasti: 0, dueFattoriAttivoDal: null }
    vi.mocked(authApi.me).mockRejectedValue(new Error('rete'))
    await passaAiCodici()

    expect(auth.professionista?.dueFattoriAttivo).toBe(true)
    expect(auth.professionista?.dueFattoriAttivoDal).toBeTruthy()
    await trova('att-salvati').trigger('click')
    await trova('att-fatto').trigger('click')
    await flushPromises()
    expect(auth.professionista?.dueFattoriAttivo).toBe(true)
    expect(wrapper.emitted('attivato')).toHaveLength(1)
  })

  it('l\'annullamento c\'è solo se l\'attivazione non è obbligatoria', async () => {
    wrapper = monta(false)
    await trova('att-annulla').trigger('click')
    expect(wrapper.emitted('annulla')).toHaveLength(1)

    wrapper.unmount()
    wrapper = monta(true)
    expect(trova('att-annulla').exists()).toBe(false)
  })

  it('dopo un errore del server il fuoco torna al campo da correggere', async () => {
    wrapper = monta()
    vi.mocked(api.avviaAttivazione).mockRejectedValueOnce(new ApiError(422, '{"message":"x"}'))
    await trova('att-password').setValue('no')
    ;(trova('att-password-invia').element as HTMLElement).focus()
    await trova('att-form-password').trigger('submit')
    await flushPromises()
    expect(document.activeElement).toBe(trova('att-password').element)

    await passaAlQr()
    vi.mocked(api.confermaAttivazione).mockRejectedValueOnce(new ApiError(422, '{"message":"x"}'))
    await trova('att-codice').setValue('000000')
    ;(document.activeElement as HTMLElement).blur()
    await trova('att-form-codice').trigger('submit')
    await flushPromises()
    expect(document.activeElement).toBe(trova('att-codice').element)
  })

  it('arrivati ai codici di recupero il fuoco è sulla spiegazione', async () => {
    wrapper = monta()
    await passaAiCodici()
    expect(document.activeElement).toBe(trova('att-codici-passo').get('p').element)
  })
})
