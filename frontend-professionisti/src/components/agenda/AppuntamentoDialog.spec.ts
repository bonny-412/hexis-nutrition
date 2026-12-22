import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { crea, type Appuntamento } from '@/api/agenda'
import { Select } from '@/components/ui/select'
import AppuntamentoDialog from './AppuntamentoDialog.vue'

vi.mock('@/api/agenda', async (originale) => ({ ...(await originale<typeof import('@/api/agenda')>()), crea: vi.fn() }))
vi.mock('@/api/pazienti', async (originale) => ({
  ...(await originale<typeof import('@/api/pazienti')>()),
  dettaglio: vi.fn(async () => ({ id: 'p1', nome: 'Anna', cognome: 'Ferri', archiviato: false })),
}))

const cerca = (nome: string) => document.querySelector<HTMLElement>(`[data-test="${nome}"]`)
const campoOra = () => cerca('appuntamento-ora') as HTMLInputElement

async function monta(props: { oraIniziale?: string; appuntamento?: Appuntamento } = {}) {
  const wrapper = mount(AppuntamentoDialog, {
    attachTo: document.body,
    props: { aperto: true, tipoIniziale: 'VISITA_STUDIO', dataIniziale: '2026-12-22', pazienteIdIniziale: 'p1', ...props },
  })
  await flushPromises()
  return wrapper
}

beforeEach(() => { vi.mocked(crea).mockClear() })
afterEach(() => { document.body.innerHTML = '' })

describe('AppuntamentoDialog: ora iniziale', () => {
  it("in creazione precompila l'ora e chiudendo subito non chiede conferma", async () => {
    const wrapper = await monta({ oraIniziale: '10:30' })
    expect(campoOra().value).toBe('10:30')

    cerca('appuntamento-annulla')!.click()
    await flushPromises()
    expect(cerca('uscita-esci')).toBeNull()
    expect(wrapper.emitted('update:aperto')).toEqual([[false]])
    wrapper.unmount()
  })

  it("in modifica ignora l'ora iniziale", async () => {
    const appuntamento = {
      id: 'v1', tipo: 'VISITA_STUDIO', data: '2026-12-22', oraInizio: '09:00', durataMinuti: 30, pazienteId: 'p1',
    } as unknown as Appuntamento
    const wrapper = await monta({ oraIniziale: '10:30', appuntamento })
    expect(campoOra().value).toBe('09:00')
    wrapper.unmount()
  })

  it('oltre le 20:00 mostra l\'errore e non salva', async () => {
    const wrapper = await monta({ oraIniziale: '19:30' })
    const durata = wrapper.findAllComponents(Select).find((s) => s.props('modelValue') === '30')!
    durata.vm.$emit('update:modelValue', '60')
    await flushPromises()

    document.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }))
    await flushPromises()
    expect(document.getElementById('appuntamento-errore-ora')?.textContent).toBe("L'appuntamento deve terminare entro le 20:00.")
    expect(crea).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it("senza ora iniziale lascia vuota l'ora", async () => {
    const wrapper = await monta()
    expect(campoOra().value).toBe('')
    wrapper.unmount()
  })
})
