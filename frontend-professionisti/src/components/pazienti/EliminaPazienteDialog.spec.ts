import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { toast } from 'vue-sonner'
import EliminaPazienteDialog from './EliminaPazienteDialog.vue'
import * as api from '@/api/pazienti'
import type { Paziente, RiepilogoEliminazione } from '@/api/pazienti'
import { ApiError, ErroreRete } from '@/api/client'
import { esportaPaziente } from '@/utils/esportaPaziente'

vi.mock('@/api/pazienti')
vi.mock('@/utils/esportaPaziente')
vi.mock('vue-sonner', () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

const paziente = { id: '1', nome: 'Mario', cognome: 'Rossi', archiviato: true } as Paziente
let wrapper: VueWrapper

async function apri(riepilogo: Partial<RiepilogoEliminazione> = {}, p = paziente) {
  vi.mocked(api.riepilogoEliminazione).mockResolvedValue({ visite: 12, piani: 3, appuntamenti: 15, statoGoogle: 'ATTIVO', ...riepilogo })
  await monta(p)
}

async function monta(p = paziente) {
  wrapper = mount(EliminaPazienteDialog, { props: { paziente: p, open: false }, attachTo: document.body })
  await wrapper.setProps({ open: true })
  await flushPromises()
}

const el = <T extends HTMLElement>(nome: string) => document.querySelector<T>(`[data-test="${nome}"]`)
const testo = () => document.body.textContent ?? ''
const conferma = () => el<HTMLButtonElement>('elimina-conferma')!

async function scrivi(valore: string) {
  const campo = el<HTMLInputElement>('elimina-cognome')!
  campo.value = valore
  campo.dispatchEvent(new Event('input', { bubbles: true }))
  await flushPromises()
}

async function elimina() {
  await scrivi('Rossi')
  conferma().click()
  await flushPromises()
}

describe('EliminaPazienteDialog', () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => wrapper.unmount())

  it('dice cosa sparisce', async () => {
    await apri()
    expect(testo()).toContain('Eliminare definitivamente Mario Rossi?')
    expect(testo()).toContain("Verranno cancellati 12 visite, 3 piani e 15 appuntamenti, insieme all'anagrafica. Non si può annullare.")
  })

  it.each([
    [{ visite: 1, piani: 0, appuntamenti: 0 }, "Verrà cancellata 1 visita, insieme all'anagrafica. Non si può annullare."],
    [{ visite: 0, piani: 1, appuntamenti: 0 }, "Verrà cancellato 1 piano, insieme all'anagrafica. Non si può annullare."],
    [{ visite: 2, piani: 0, appuntamenti: 1 }, "Verranno cancellati 2 visite e 1 appuntamento, insieme all'anagrafica. Non si può annullare."],
    [{ visite: 0, piani: 0, appuntamenti: 0 }, "Verrà cancellata l'anagrafica. Non si può annullare."],
  ])('conta con i singolari giusti: %o', async (numeri, atteso) => {
    await apri(numeri)
    expect(testo()).toContain(atteso)
  })

  it.each([['', true], ['Ross', true], ['Rossi', false], ['  rossi ', false]])('con «%s» il pulsante è spento: %s', async (scritto, spento) => {
    await apri()
    await scrivi(scritto)
    expect(conferma().disabled).toBe(spento)
  })

  it.each([["D'Amico", 'D’Amico'], ['De  Luca', 'de luca'], ['Nicolò', 'Nicolo\u0300']])('accetta il cognome %s scritto %s', async (cognome, scritto) => {
    await apri({}, { ...paziente, cognome })
    await scrivi(scritto)
    expect(conferma().disabled).toBe(false)
  })

  it('riaprendola il campo è vuoto', async () => {
    await apri()
    await scrivi('Rossi')
    await wrapper.setProps({ open: false })
    await wrapper.setProps({ open: true })
    await flushPromises()
    expect(el<HTMLInputElement>('elimina-cognome')!.value).toBe('')
    expect(conferma().disabled).toBe(true)
  })

  it('senza i conteggi non si conferma, e si può riprovare', async () => {
    vi.mocked(api.riepilogoEliminazione).mockRejectedValueOnce(new ErroreRete(null))
    await monta()
    expect(el('elimina-cognome')).toBeNull()
    expect(conferma().disabled).toBe(true)

    vi.mocked(api.riepilogoEliminazione).mockResolvedValue({ visite: 1, piani: 1, appuntamenti: 1, statoGoogle: null })
    el('elimina-riprova')!.click()
    await flushPromises()
    expect(el('elimina-cognome')).not.toBeNull()
  })

  const A_MANO = 'Se hai usato Google Calendar, gli eventi già inviati potrebbero essere ancora lì: controllali a mano.'
  const DOPO = 'Gli eventi su Google Calendar verranno cancellati quando il collegamento tornerà attivo.'
  it.each([
    ['ATTIVO', null], [null, A_MANO], ['SCOLLEGANDO', A_MANO], ['DA_RIFARE', DOPO], ['SOSPESO', DOPO],
  ] as const)('Google %s: %s', async (statoGoogle, atteso) => {
    await apri({ statoGoogle })
    if (atteso) expect(testo()).toContain(atteso)
    else expect(testo()).not.toContain('Google')
  })

  it('propone di esportare prima, senza chiudersi', async () => {
    await apri()
    el('elimina-esporta')!.click()
    await flushPromises()
    expect(esportaPaziente).toHaveBeenCalledWith('1')
    expect(wrapper.emitted('update:open')).toBeUndefined()
  })

  it('elimina, avvisa e si chiude', async () => {
    await apri()
    vi.mocked(api.elimina).mockResolvedValue(undefined)
    await elimina()
    expect(api.elimina).toHaveBeenCalledWith('1')
    expect(toast.success).toHaveBeenCalledWith('Paziente eliminato definitivamente.')
    expect(wrapper.emitted('eliminato')).toHaveLength(1)
    expect(wrapper.emitted('update:open')).toEqual([[false]])
  })

  it('un paziente già eliminato altrove vale come eliminato', async () => {
    await apri()
    vi.mocked(api.elimina).mockRejectedValue(new ApiError(404, ''))
    await elimina()
    expect(wrapper.emitted('eliminato')).toHaveLength(1)
  })

  it('se è già sparito quando si apre, lo tratta come eliminato', async () => {
    vi.mocked(api.riepilogoEliminazione).mockRejectedValue(new ApiError(404, ''))
    await monta()
    expect(wrapper.emitted('eliminato')).toHaveLength(1)
  })

  it('ripristinato nel frattempo: lo segnala e resta aperta con la spiegazione del server', async () => {
    await apri()
    vi.mocked(api.elimina).mockRejectedValue(new ApiError(409, JSON.stringify({ message: 'Il paziente non è archiviato: archivialo prima di eliminarlo.' })))
    await elimina()
    expect(testo()).toContain('Il paziente non è archiviato: archivialo prima di eliminarlo.')
    expect(wrapper.emitted('ripristinato')).toHaveLength(1)
    expect(wrapper.emitted('eliminato')).toBeUndefined()
    expect(wrapper.emitted('update:open')).toBeUndefined()
  })

  it('errore di rete: resta aperta e si può riprovare', async () => {
    await apri()
    vi.mocked(api.elimina).mockRejectedValue(new ErroreRete(null))
    await elimina()
    expect(testo()).toContain('Non è stato possibile eliminare il paziente. Riprova.')
    expect(conferma().disabled).toBe(false)
    expect(wrapper.emitted('eliminato')).toBeUndefined()
  })

  it('Esc durante l’eliminazione non chiude: l’esito si deve vedere', async () => {
    await apri()
    let fallisci!: (e: unknown) => void
    vi.mocked(api.elimina).mockReturnValue(new Promise((_, no) => { fallisci = no }))
    await elimina()
    const esc = () => document.querySelector('[role="alertdialog"]')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }))
    esc()
    await flushPromises()
    expect(wrapper.emitted('update:open')).toBeUndefined()

    fallisci(new ErroreRete(null))
    await flushPromises()
    expect(testo()).toContain('Non è stato possibile eliminare il paziente. Riprova.')
    esc()
    await flushPromises()
    expect(wrapper.emitted('update:open')).toEqual([[false]])
  })

  it('un doppio clic manda una sola richiesta', async () => {
    await apri()
    vi.mocked(api.elimina).mockReturnValue(new Promise(() => {}))
    await scrivi('Rossi')
    conferma().click()
    conferma().click()
    await flushPromises()
    expect(api.elimina).toHaveBeenCalledTimes(1)
  })
})
