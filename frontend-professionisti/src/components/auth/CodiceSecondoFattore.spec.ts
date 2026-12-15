import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { useAuthStore } from '@/stores/auth'
import { ApiError, ErroreRete } from '@/api/client'
import CodiceSecondoFattore from './CodiceSecondoFattore.vue'

// Passo del codice dopo la password (spec §5): campo a 6 cifre, "Ricorda questo dispositivo", codice di recupero.
describe('CodiceSecondoFattore', () => {
  function monta() {
    const wrapper = mount(CodiceSecondoFattore, {
      props: { sfida: 's1' },
      global: { plugins: [createTestingPinia()] },
    })
    return { wrapper, auth: useAuthStore() }
  }

  const campo = (w: ReturnType<typeof monta>['wrapper']) => w.find('[data-test="codice-campo"]')
  const errore = (w: ReturnType<typeof monta>['wrapper']) => w.find('[data-test="codice-errore"]')

  beforeEach(() => vi.clearAllMocks())

  it('il campo è testuale, numerico, da un codice monouso', () => {
    const { wrapper } = monta()

    expect(campo(wrapper).attributes('type')).not.toBe('number')
    expect(campo(wrapper).attributes('inputmode')).toBe('numeric')
    expect(campo(wrapper).attributes('autocomplete')).toBe('one-time-code')
    expect(campo(wrapper).attributes('maxlength')).toBe('12')
    expect(wrapper.text()).toContain('Ricorda questo dispositivo per 30 giorni')
  })

  it('invia il codice senza spazi e "ricorda" com\'è, poi emette fatto', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockResolvedValue({})

    await campo(wrapper).setValue('123 \u00a0 456')
    await wrapper.find('[data-test="codice-ricorda"]').trigger('click')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(auth.confermaCodice).toHaveBeenCalledWith('s1', { codice: '123456' }, true)
    expect(wrapper.emitted('fatto')).toHaveLength(1)
  })

  it('senza codice o con un codice incompleto non chiama l\'API, e l\'errore sparisce appena si corregge', async () => {
    const { wrapper, auth } = monta()

    await wrapper.find('form').trigger('submit')
    expect(errore(wrapper).text()).toBe('Il codice è obbligatorio.')

    await campo(wrapper).setValue('12')
    await wrapper.find('form').trigger('submit')
    expect(errore(wrapper).text()).toBe('Il codice ha 6 cifre.')

    await campo(wrapper).setValue('123456')
    expect(errore(wrapper).exists()).toBe(false)
    expect(auth.confermaCodice).not.toHaveBeenCalled()
  })

  it('un codice con lettere non parte: errore di formato', async () => {
    const { wrapper, auth } = monta()

    await campo(wrapper).setValue('12a456')
    await wrapper.find('form').trigger('submit')

    expect(errore(wrapper).text()).toBe('Il codice ha 6 cifre.')
    expect(auth.confermaCodice).not.toHaveBeenCalled()
  })

  it('"Usa un codice di recupero" cambia il campo, nasconde "Ricorda" e invia il codice di recupero', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockResolvedValue({ codiciRecuperoRimasti: 9 })

    await wrapper.find('[data-test="codice-usa-recupero"]').trigger('click')

    expect(wrapper.find('[data-test="codice-ricorda"]').exists()).toBe(false)
    expect(campo(wrapper).attributes('maxlength')).toBe('19')
    expect(campo(wrapper).attributes('inputmode')).not.toBe('numeric')

    await campo(wrapper).setValue('7kq2-m9xd-4trb-h6wz')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(auth.confermaCodice).toHaveBeenCalledWith('s1', { codiceRecupero: '7kq2-m9xd-4trb-h6wz' }, false)
    expect(wrapper.emitted('fatto')![0]).toEqual([{ codiciRecuperoRimasti: 9 }])
  })

  it('un codice di recupero di lunghezza sbagliata non parte', async () => {
    const { wrapper, auth } = monta()
    await wrapper.find('[data-test="codice-usa-recupero"]').trigger('click')

    await campo(wrapper).setValue('7KQ2-M9XD')
    await wrapper.find('form').trigger('submit')

    expect(errore(wrapper).text()).toBe('Il codice di recupero ha 16 caratteri.')
    expect(auth.confermaCodice).not.toHaveBeenCalled()
  })

  it('si può tornare al codice dell\'app dal codice di recupero', async () => {
    const { wrapper } = monta()
    await wrapper.find('[data-test="codice-usa-recupero"]').trigger('click')

    await wrapper.find('[data-test="codice-usa-app"]').trigger('click')

    expect(wrapper.find('[data-test="codice-ricorda"]').exists()).toBe(true)
  })

  async function invia(wrapper: ReturnType<typeof monta>['wrapper']) {
    await campo(wrapper).setValue('123456')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
  }

  it('401 codice errato: lo dice e resta sul campo', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(new ApiError(401, '{"status":401,"message":"Codice non valido."}', undefined))

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Il codice non è corretto.')
    expect(wrapper.emitted('ricomincia')).toBeUndefined()
  })

  it('401 sfida scaduta: si ricomincia dalla password con il messaggio', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(
      new ApiError(401, '{"status":401,"codice":"SFIDA_SCADUTA","message":"Codice scaduto, inserisci di nuovo la password."}', 'SFIDA_SCADUTA'),
    )

    await invia(wrapper)

    expect(wrapper.emitted('ricomincia')![0]).toEqual(['Codice scaduto, inserisci di nuovo la password.'])
  })

  it('429 mostra il messaggio del server', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(
      new ApiError(429, '{"status":429,"message":"Troppi tentativi. Riprova tra 15 minuti."}'),
    )

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Troppi tentativi. Riprova tra 15 minuti.')
  })

  it('409 chiave illeggibile: invita a contattare l\'assistenza', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(new ApiError(409, '{"message":"x"}'))

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Non è possibile verificare il codice: contatta l\'assistenza.')
  })

  it('400 formato non valido', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(new ApiError(400, '{"message":"Formato non valido"}'))

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Il codice non ha un formato valido.')
  })

  it('errore di rete: server non raggiungibile', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(new ErroreRete(new TypeError('Failed to fetch')))

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Server non raggiungibile. Riprova tra poco.')
  })

  it('"Indietro" torna alla password senza messaggio', async () => {
    const { wrapper } = monta()

    await wrapper.find('[data-test="codice-indietro"]').trigger('click')

    expect(wrapper.emitted('ricomincia')![0]).toEqual([])
  })

  it('un 401 che parla di "scaduto" ma senza il codice SFIDA_SCADUTA resta un codice errato', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(new ApiError(401, '{"message":"Codice scaduto"}'))

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Il codice non è corretto.')
    expect(wrapper.emitted('ricomincia')).toBeUndefined()
  })

  it('un altro 4xx mostra il messaggio del server', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockRejectedValue(new ApiError(403, '{"message":"Accesso riservato ai professionisti"}'))

    await invia(wrapper)

    expect(errore(wrapper).text()).toBe('Accesso riservato ai professionisti')
  })

  it('segnala di essere occupato mentre verifica il codice', async () => {
    const { wrapper, auth } = monta()
    let risolvi!: (v: object) => void
    vi.mocked(auth.confermaCodice).mockReturnValue(new Promise((ok) => { risolvi = ok }))

    await campo(wrapper).setValue('123456')
    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('occupato')!.at(-1)).toEqual([true])

    risolvi({})
    await flushPromises()
    expect(wrapper.emitted('occupato')!.at(-1)).toEqual([false])
  })

  it('con il codice dell\'app non porta con sé i codici di recupero rimasti', async () => {
    const { wrapper, auth } = monta()
    vi.mocked(auth.confermaCodice).mockResolvedValue({ codiciRecuperoRimasti: 4 })

    await invia(wrapper)

    expect(wrapper.emitted('fatto')![0]).toEqual([{}])
  })
})
