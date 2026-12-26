import { describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import AlimentiListView from './AlimentiListView.vue'
import * as alimentiApi from '@/api/alimenti'
import type { Alimento, PaginaAlimenti } from '@/api/alimenti'

vi.mock('@/api/alimenti')
vi.mock('vue-sonner', () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

function creaRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: { template: '<div/>' } },
      { path: '/agenda', name: 'agenda', component: { template: '<div/>' } },
      { path: '/pazienti', name: 'pazienti', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: AlimentiListView },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
}

const alimentoEsempio: Alimento = {
  id: '1', nome: 'Petto di pollo, crudo', categoria: 'Carni', quantitaG: 100, kcal: 165, proteineG: 31, grassiG: 3.6,
  carboidratiG: 0, acquaG: 65, fibreG: null, zuccheriG: null, ferroMg: 1, calcioMg: 15, sodioMg: 74, bda: true,
}

const alimentoCustomEsempio: Alimento = {
  id: '2', nome: 'Snack in busta', categoria: 'Snack', quantitaG: 30, kcal: 140, proteineG: 2, grassiG: 7,
  carboidratiG: 18, acquaG: null, fibreG: null, zuccheriG: null, ferroMg: null, calcioMg: null, sodioMg: null, bda: false,
}

function paginaCon(contenuto: Alimento[]): PaginaAlimenti {
  return { contenuto, paginaCorrente: 0, dimensionePagina: 20, totaleElementi: contenuto.length, totalePagine: 1 }
}

async function montaView() {
  const router = creaRouter()
  router.push('/alimenti')
  await router.isReady()
  const wrapper = mount(AlimentiListView, {
    global: { plugins: [router, createTestingPinia()] },
  })
  await flushPromises()
  return wrapper
}

describe('AlimentiListView', () => {
  it('mostra uno stato di caricamento e poi la tabella popolata dopo la ricerca', async () => {
    let risolvi!: (valore: PaginaAlimenti) => void
    vi.mocked(alimentiApi.cerca).mockReturnValue(new Promise((resolve) => { risolvi = resolve }))

    const router = creaRouter()
    router.push('/alimenti')
    await router.isReady()
    const wrapper = mount(AlimentiListView, {
      global: { plugins: [router, createTestingPinia()] },
    })
    await flushPromises()

    expect(wrapper.findAll('tbody tr').length).toBe(0)
    expect(wrapper.findAll('.animate-pulse').length).toBeGreaterThan(0)

    risolvi(paginaCon([alimentoEsempio]))
    await flushPromises()

    expect(wrapper.findAll('.animate-pulse').length).toBe(0)
    expect(wrapper.findAll('tbody tr').length).toBe(1)
    expect(wrapper.text()).toContain('Petto di pollo, crudo')
    expect(wrapper.text()).toContain('BDA')
  })

  it('chiama cerca() al montaggio con fonte TUTTI', async () => {
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([alimentoEsempio]))
    await montaView()

    expect(alimentiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ fonte: 'TUTTI', pagina: 0 }))
  })

  it('il click su un chip di fonte cambia lo stato attivo del chip e richiama cerca() con il filtro', async () => {
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([alimentoEsempio]))
    const wrapper = await montaView()
    vi.mocked(alimentiApi.cerca).mockClear()

    const chipTutti = wrapper.findAll('button').find((b) => b.text() === 'Tutti')
    const chipBda = wrapper.findAll('button').find((b) => b.text() === 'Banca dati (BDA)')
    expect(chipTutti?.attributes('aria-pressed')).toBe('true')
    expect(chipBda?.attributes('aria-pressed')).toBe('false')

    await chipBda?.trigger('click')
    await flushPromises()

    expect(chipBda?.attributes('aria-pressed')).toBe('true')
    expect(chipTutti?.attributes('aria-pressed')).toBe('false')
    expect(alimentiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ fonte: 'BDA', pagina: 0 }))
  })

  it('il click sull\'header Alimento cicla asc → desc → nessun ordinamento su tre click', async () => {
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([alimentoEsempio]))
    const wrapper = await montaView()
    vi.mocked(alimentiApi.cerca).mockClear()

    const headerAlimento = wrapper.findAll('button').find((b) => b.text().includes('Alimento'))

    await headerAlimento?.trigger('click')
    await flushPromises()
    expect(alimentiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ ordinaPer: 'nome', direzione: 'asc' }))

    await headerAlimento?.trigger('click')
    await flushPromises()
    expect(alimentiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ ordinaPer: 'nome', direzione: 'desc' }))

    await headerAlimento?.trigger('click')
    await flushPromises()
    expect(alimentiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ ordinaPer: undefined, direzione: 'asc' }))
  })

  it('dice per quanti grammi valgono i numeri, sia per gli alimenti BDA sia per i personalizzati', async () => {
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([alimentoEsempio, alimentoCustomEsempio]))
    const wrapper = await montaView()

    const righe = wrapper.findAll('tbody tr')
    expect(righe[0].text()).toContain('valori per 100 g')
    expect(righe[1].text()).toContain('valori per 30 g')
  })

  it('mostra un errore con bottone Riprova se il caricamento fallisce, e Riprova richiama cerca()', async () => {
    vi.mocked(alimentiApi.cerca).mockRejectedValue(new Error('500'))
    const wrapper = await montaView()

    expect(wrapper.text()).toContain('Non è stato possibile caricare gli alimenti.')

    vi.mocked(alimentiApi.cerca).mockResolvedValueOnce(paginaCon([alimentoEsempio]))
    const riprova = wrapper.findAll('button').find((b) => b.text() === 'Riprova')
    await riprova?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('Petto di pollo, crudo')
  })

  it('mostra lo stato vuoto se non ci sono alimenti', async () => {
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([]))
    const wrapper = await montaView()

    expect(wrapper.text()).toContain('Nessun alimento trovato')
  })

  it('lo stato vuoto mostra un bottone Pulisci filtri che resetta ricerca e fonte', async () => {
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([alimentoEsempio]))
    const wrapper = await montaView()

    vi.mocked(alimentiApi.cerca).mockResolvedValueOnce(paginaCon([]))
    const chipBda = wrapper.findAll('button').find((b) => b.text() === 'Banca dati (BDA)')
    await chipBda?.trigger('click')
    await flushPromises()

    const pulisci = wrapper.findAll('button').find((b) => b.text() === 'Pulisci filtri')
    expect(pulisci).toBeDefined()

    vi.mocked(alimentiApi.cerca).mockClear()
    vi.mocked(alimentiApi.cerca).mockResolvedValue(paginaCon([alimentoEsempio]))
    await pulisci?.trigger('click')
    await flushPromises()

    expect(alimentiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ fonte: 'TUTTI', ricerca: undefined, pagina: 0 }))
  })
})
