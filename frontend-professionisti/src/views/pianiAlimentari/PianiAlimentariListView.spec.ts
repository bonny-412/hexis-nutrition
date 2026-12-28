import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import PianiAlimentariListView from './PianiAlimentariListView.vue'
import * as api from '@/api/pianiAlimentari'

vi.mock('@/api/pianiAlimentari')

async function creaRouter(percorso = '/piani-alimentari') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: { template: '<div/>' } },
      { path: '/agenda', name: 'agenda', component: { template: '<div/>' } },
      { path: '/pazienti', name: 'pazienti', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: PianiAlimentariListView },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
  router.push(percorso)
  await router.isReady()
  return router
}

function montaView(router: Awaited<ReturnType<typeof creaRouter>>) {
  return mount(PianiAlimentariListView, { global: { plugins: [router, createTestingPinia()] } })
}

describe('PianiAlimentariListView', () => {
  beforeEach(() => {
    vi.mocked(api.cerca).mockResolvedValue({
      contenuto: [
        { id: '1', pazienteNomeCompleto: 'Mario Bianchi', pazienteNome: 'Mario', pazienteCognome: 'Bianchi', pazienteEmail: 'mario@example.com', nome: 'Ipertrofia · fase 2', stato: 'ATTIVO', obiettivoKcal: 2800, modalita: 'PASTI', dataInizio: '2026-09-05', dataFine: '2026-09-18' },
      ],
      paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 1, totalePagine: 1,
    })
  })

  it('carica e mostra i piani alla creazione del componente', async () => {
    const router = await creaRouter()
    const wrapper = montaView(router)
    await vi.waitFor(() => expect(api.cerca).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    expect(wrapper.text()).toContain('Mario Bianchi')
    expect(wrapper.text()).toContain('Ipertrofia · fase 2')
  })

  it('il chip di stato filtra la ricerca e riporta la pagina a 0', async () => {
    const router = await creaRouter()
    const wrapper = montaView(router)
    await vi.waitFor(() => expect(api.cerca).toHaveBeenCalled())

    await wrapper.find('[data-test="chip-stato-ATTIVO"]').trigger('click')

    await vi.waitFor(() =>
      expect(api.cerca).toHaveBeenCalledWith(expect.objectContaining({ stato: 'ATTIVO', pagina: 0 })),
    )
  })

  it('applica le scadenze e lo stato della Dashboard già alla prima richiesta', async () => {
    vi.mocked(api.cerca).mockClear()
    const router = await creaRouter('/piani-alimentari?stato=ATTIVO&dataFineDa=2026-11-25&dataFineA=2026-12-02')
    const wrapper = montaView(router)
    await vi.waitFor(() => expect(api.cerca).toHaveBeenCalledTimes(1))
    expect(api.cerca).toHaveBeenCalledWith(expect.objectContaining({
      stato: 'ATTIVO', dataFineDa: '2026-11-25', dataFineA: '2026-12-02', ordinaPer: 'dataFine', direzione: 'asc',
    }))
    expect(wrapper.get('[data-test="chip-stato-ATTIVO"]').attributes('aria-pressed')).toBe('true')

    await router.push('/piani-alimentari?stato=BOZZA')
    await vi.waitFor(() => expect(api.cerca).toHaveBeenLastCalledWith(expect.objectContaining({
      stato: 'BOZZA', dataFineDa: undefined, dataFineA: undefined,
    })))
    expect(wrapper.get('[data-test="chip-stato-BOZZA"]').attributes('aria-pressed')).toBe('true')
    wrapper.unmount()
  })

  it('senza filtri e senza piani mostra lo stato vuoto che invita a creare il primo piano', async () => {
    vi.mocked(api.cerca).mockResolvedValue({ contenuto: [], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 0, totalePagine: 0 })
    const router = await creaRouter()
    const wrapper = montaView(router)
    await vi.waitFor(() => expect(api.cerca).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    expect(wrapper.text()).toContain('Nessun piano presente')
    expect(wrapper.text()).not.toContain('Nessun risultato trovato')
    expect(wrapper.findAll('a').some((a) => a.attributes('href') === '/piani-alimentari/nuovo' && a.text() === 'Nuovo piano')).toBe(true)
  })

  it('il pulsante "Filtri" sta sulla riga della ricerca e dice se il pannello è aperto', async () => {
    const router = await creaRouter()
    const wrapper = montaView(router)
    await vi.waitFor(() => expect(api.cerca).toHaveBeenCalled())
    const filtri = wrapper.get('[data-test="filtri-avanzati-toggle"]')

    expect(filtri.element.parentElement?.querySelector('input[type="search"]')).not.toBeNull()
    expect(filtri.text()).toBe('Filtri')
    expect(filtri.attributes('aria-label')).toBeUndefined()
    expect(filtri.attributes('aria-expanded')).toBe('false')
    expect(wrapper.text()).not.toContain('Nessuno attivo')
    await filtri.trigger('click')
    expect(filtri.attributes('aria-expanded')).toBe('true')
    wrapper.unmount()
  })

  it('i filtri arrivati dall\'indirizzo si leggono sul pulsante anche a pannello chiuso', async () => {
    const router = await creaRouter('/piani-alimentari?dataFineDa=2026-11-25&dataFineA=2026-12-02')
    const wrapper = montaView(router)
    await vi.waitFor(() => expect(api.cerca).toHaveBeenCalled())
    const filtri = wrapper.get('[data-test="filtri-avanzati-toggle"]')
    await filtri.trigger('click')

    expect(filtri.attributes('aria-expanded')).toBe('false')
    expect(filtri.text()).toBe('Filtri · 2')
    expect(filtri.attributes('aria-label')).toBe('Filtri, 2 attivi')
    wrapper.unmount()
  })

  it('in vista schede toglie il riquadro esterno e la paginazione ha il suo', async () => {
    localStorage.setItem('hexis.vista.piani', 'schede')
    const router = await creaRouter()
    const wrapper = montaView(router)
    localStorage.removeItem('hexis.vista.piani')
    await vi.waitFor(() => expect(wrapper.find('[data-test="schede-piani"]').exists()).toBe(true))

    expect(wrapper.get('[data-test="riquadro-elenco"]').classes().filter((c) => /border|bg-|rounded/.test(c))).toEqual([])
    expect(wrapper.get('[data-test="schede-piani"]').classes()).not.toContain('p-3')
    expect(wrapper.get('[data-test="paginazione"]').classes()).toEqual(expect.arrayContaining(['border', 'rounded-2xl']))
    wrapper.unmount()
  })

  describe('stato vuoto', () => {
    const VUOTA = { contenuto: [], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 0, totalePagine: 0 }

    async function cercaSenzaRisultati(percorso?: string) {
      vi.mocked(api.cerca).mockResolvedValue(VUOTA)
      const router = await creaRouter(percorso)
      const wrapper = mount(PianiAlimentariListView, { attachTo: document.body, global: { plugins: [router, createTestingPinia()] } })
      const campo = wrapper.get<HTMLInputElement>('input[type="search"]')
      await campo.setValue('xyz')
      const pulsante = (testo: string) => wrapper.findAll('button').find((b) => b.text() === testo)
      return { wrapper, campo, pulsante }
    }

    it('con la sola ricerca ripete il testo cercato, e «Cancella ricerca» riporta il cursore nel campo', async () => {
      const { wrapper, campo, pulsante } = await cercaSenzaRisultati()
      await vi.waitFor(() => expect(wrapper.text()).toContain('Nessun piano per «xyz»'))
      await pulsante('Cancella ricerca')!.trigger('click')
      expect(campo.element.value).toBe('')
      expect(document.activeElement).toBe(campo.element)
      wrapper.unmount()
    })

    it('con un filtro attivo parla dei filtri', async () => {
      const { wrapper, pulsante } = await cercaSenzaRisultati('/piani-alimentari?stato=ATTIVO')
      await vi.waitFor(() => expect(api.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ stato: 'ATTIVO', ricerca: 'xyz' })))
      await vi.waitFor(() => expect(wrapper.text()).toContain('Nessun risultato trovato'))
      expect(pulsante('Pulisci filtri')).toBeDefined()
      expect(pulsante('Cancella ricerca')).toBeUndefined()
      wrapper.unmount()
    })
  })
})
