import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import AgendaView from './AgendaView.vue'
import AgendaGiorno from '@/components/agenda/AgendaGiorno.vue'
import AgendaSettimana from '@/components/agenda/AgendaSettimana.vue'
import AgendaToolbar from '@/components/agenda/AgendaToolbar.vue'
import AppuntamentoDialog from '@/components/agenda/AppuntamentoDialog.vue'
import AppuntamentoDettaglioDialog from '@/components/agenda/AppuntamentoDettaglioDialog.vue'
import * as agendaApi from '@/api/agenda'
import type { Appuntamento } from '@/api/agenda'

vi.mock('@/api/agenda')

const GIORNO = '2026-11-27'

function appuntamento(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'id', tipo: 'BLOCCO', stato: null, data: GIORNO, oraInizio: '19:00', durataMinuti: null,
    dataFine: GIORNO, oraFine: '20:00', giornataIntera: false,
    pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: 'Dentista', linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    ...parziale,
  }
}

const blocco = appuntamento({ id: 'blocco-1' })
const visita = appuntamento({
  id: 'visita-1', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', oraInizio: '10:00', durataMinuti: 30,
  dataFine: null, oraFine: null, pazienteId: 'paz-1', pazienteNome: 'Mario', pazienteCognome: 'Rossi', testo: null,
})

function creaRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: { template: '<div/>' } },
      { path: '/agenda', name: 'agenda', component: AgendaView },
      { path: '/pazienti', name: 'pazienti', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
}

async function montaAgenda() {
  const router = creaRouter()
  await router.push(`/agenda?data=${GIORNO}&vista=giorno`)
  await router.isReady()
  const wrapper = mount(AgendaView, { attachTo: document.body, global: { plugins: [router, createTestingPinia()] } })
  await flushPromises()
  return wrapper
}

function clicca(testo: string) {
  const pulsante = Array.from(document.querySelectorAll('button')).find((b) => b.textContent?.trim() === testo)
  expect(pulsante, `pulsante "${testo}"`).toBeDefined()
  pulsante?.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }))
}

beforeEach(() => {
  vi.mocked(agendaApi.elenco).mockResolvedValue([blocco, visita])
  vi.mocked(agendaApi.elimina).mockResolvedValue()
  vi.mocked(agendaApi.annulla).mockResolvedValue()
})

afterEach(() => {
  vi.clearAllMocks()
  document.body.innerHTML = ''
})

// Regressione: AlertDialogAction chiude il dialog (v-model:open = false) prima di eseguire il @click.
// Se la chiusura azzera l'elemento scelto, la conferma non chiama mai il backend.
describe('AgendaView — conferme', () => {
  it('conferma l\'eliminazione di un\'indisponibilità e chiama il backend con il suo id', async () => {
    const wrapper = await montaAgenda()

    wrapper.getComponent(AgendaGiorno).vm.$emit('azione', blocco, 'ELIMINA')
    await flushPromises()
    clicca('Elimina indisponibilità')
    await flushPromises()

    expect(agendaApi.elimina).toHaveBeenCalledWith('blocco-1')
    wrapper.unmount()
  })

  it('conferma l\'annullamento di una visita e chiama il backend con il suo id', async () => {
    const wrapper = await montaAgenda()

    wrapper.getComponent(AgendaGiorno).vm.$emit('azione', visita, 'ANNULLA')
    await flushPromises()
    const impegno = document.querySelector('[data-test="annulla-impegno"]')?.textContent
    expect(impegno).toMatch(/^Mario Rossi, .+ alle 10:00$/)
    clicca('Annulla appuntamento')
    await flushPromises()

    expect(agendaApi.annulla).toHaveBeenCalledWith('visita-1')
    wrapper.unmount()
  })
})

describe('AgendaView — barra e riquadro', () => {
  it('mette barra e vista nello stesso riquadro, con il titolo solo per gli screen reader e senza legenda', async () => {
    const wrapper = await montaAgenda()

    const titolo = wrapper.get('h1')
    expect(titolo.text()).toBe('Agenda')
    expect(titolo.classes()).toContain('sr-only')
    const riquadro = wrapper.get('[data-test="agenda-riquadro"]')
    expect(riquadro.findComponent(AgendaToolbar).exists()).toBe(true)
    expect(riquadro.findComponent(AgendaGiorno).exists()).toBe(true)
    expect(wrapper.find('[data-test="agenda-legenda"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('passa alla vista solo i tipi visibili e le dice che il filtro è attivo', async () => {
    const wrapper = await montaAgenda()
    const vista = wrapper.getComponent(AgendaGiorno)
    expect(vista.props('filtroAttivo')).toBe(false)

    wrapper.getComponent(AgendaToolbar).vm.$emit('update:visibili', new Set(['STUDIO']))
    await flushPromises()

    expect(vista.props('appuntamenti')).toEqual([visita])
    expect(vista.props('tutti')).toEqual([blocco, visita])
    expect(vista.props('filtroAttivo')).toBe(true)
    wrapper.unmount()
  })

  it('apre il dettaglio da `?evento=` anche se il suo tipo è nascosto', async () => {
    const promemoria = appuntamento({ id: '11111111-1111-1111-1111-111111111111', tipo: 'PROMEMORIA', oraFine: null, dataFine: null })
    vi.mocked(agendaApi.elenco).mockResolvedValue([promemoria])
    const wrapper = await montaAgenda()
    wrapper.getComponent(AgendaToolbar).vm.$emit('update:visibili', new Set(['STUDIO']))
    await flushPromises()

    await wrapper.vm.$router.push(`/agenda?evento=${promemoria.id}&data=${GIORNO}`)
    await flushPromises()

    const dettaglio = wrapper.getComponent(AppuntamentoDettaglioDialog)
    expect(dettaglio.props('aperto')).toBe(true)
    expect(dettaglio.props('appuntamento')).toEqual(promemoria)
    wrapper.unmount()
  })

  it('apre il dialog con data e ora del clic, e le dimentica con «Nuovo appuntamento» dal menu', async () => {
    const wrapper = await montaAgenda()
    wrapper.getComponent(AgendaToolbar).vm.$emit('update:vista', 'SETTIMANA')
    await flushPromises()
    const dialog = wrapper.getComponent(AppuntamentoDialog)

    wrapper.getComponent(AgendaSettimana).vm.$emit('nuovo', '2026-12-22', '10:30')
    await flushPromises()
    expect(dialog.props()).toMatchObject({ aperto: true, dataIniziale: '2026-12-22', oraIniziale: '10:30' })

    dialog.vm.$emit('update:aperto', false)
    wrapper.getComponent(AgendaToolbar).vm.$emit('nuovo', 'VISITA_STUDIO')
    await flushPromises()
    expect(dialog.props()).toMatchObject({ aperto: true, dataIniziale: GIORNO, oraIniziale: null })
    wrapper.unmount()
  })

  it('da Settimana «apriGiorno» porta alla vista Giorno', async () => {
    const wrapper = await montaAgenda()
    wrapper.getComponent(AgendaToolbar).vm.$emit('update:vista', 'SETTIMANA')
    await flushPromises()

    wrapper.getComponent(AgendaSettimana).vm.$emit('apriGiorno', '2026-11-25')
    await flushPromises()

    expect(wrapper.getComponent(AgendaGiorno).props('giorno')).toBe('2026-11-25')
    wrapper.unmount()
  })
})
