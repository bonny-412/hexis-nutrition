import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import AvvisiGoogleCalendar from './AvvisiGoogleCalendar.vue'
import * as api from '@/api/googleCalendar'

vi.mock('@/api/googleCalendar')

afterEach(() => vi.clearAllMocks())

describe('AvvisiGoogleCalendar', () => {
  it('avvisoSospeso_linkImpostazioni', async () => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue({
      disponibile: true, collegato: true, email: 'dott@gmail.com', stato: 'SOSPESO',
      ultimoInvio: null, ultimaLettura: null, inAttesa: 0, conErrore: 0,
      sospesoDal: '2026-12-10T09:00:00Z', motivoSospensione: 'RESET_PASSWORD', dettagli: 'RIDOTTI',
      dettagliDaAggiornare: 0, dettagliNonRaggiungibili: 0,
    })
    vi.mocked(api.avvisiGoogleCalendar).mockResolvedValue([])
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/impostazioni', component: { template: '<div/>' } }] })
    const wrapper = mount(AvvisiGoogleCalendar, { global: { plugins: [router] } })
    await flushPromises()
    const avviso = wrapper.find('[data-test="avviso-sospeso"]')
    expect(avviso.exists()).toBe(true)
    expect(avviso.find('a').attributes('href')).toBe('/impostazioni')
    expect(wrapper.find('[data-test="avviso-da-rifare"]').exists()).toBe(false)
  })

  it.each([
    [null, 'Avviso su Google Calendar'],
    ['app-1', 'Una modifica fatta su Google'],
  ])('titoloAvvisi_appuntamento_%s', async (appuntamentoId, titolo) => {
    vi.mocked(api.statoGoogleCalendar).mockResolvedValue({
      disponibile: true, collegato: true, email: 'dott@gmail.com', stato: 'ATTIVO',
      ultimoInvio: null, ultimaLettura: null, inAttesa: 0, conErrore: 0,
      sospesoDal: null, motivoSospensione: null, dettagli: 'RIDOTTI', dettagliDaAggiornare: 0, dettagliNonRaggiungibili: 0,
    })
    vi.mocked(api.avvisiGoogleCalendar).mockResolvedValue([
      { id: 'a1', appuntamentoId, testo: 'Testo', creatoIl: '2026-12-21T09:00:00Z' },
    ])
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { template: '<div/>' } }] })
    const wrapper = mount(AvvisiGoogleCalendar, { global: { plugins: [router] } })
    await flushPromises()
    expect(wrapper.find('[data-test="avvisi-lista"]').text()).toContain(titolo)
  })
})
