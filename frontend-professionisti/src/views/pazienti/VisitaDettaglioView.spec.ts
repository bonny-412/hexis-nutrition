import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createMemoryHistory, createRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import VisitaDettaglioView from './VisitaDettaglioView.vue'
import * as pazientiApi from '@/api/pazienti'
import { ApiError } from '@/api/client'
import type { Bia, Paziente, Plicometria, Visita } from '@/api/pazienti'

vi.mock('@/api/pazienti')
vi.mock('vue-sonner', () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

const vuoto = { template: '<div/>' }
const NOMI = ['agenda', 'pazienti', 'alimenti', 'piani-alimentari', 'login', 'impostazioni']

const paziente = (altro: Partial<Paziente> = {}) => ({ id: 'p1', nome: 'Luca', cognome: 'Verdi', email: 'l@example.com', dataNascita: '1990-01-01', sesso: 'M', archiviato: false, ...altro }) as Paziente
const BIA: Bia = {
  origine: 'CSV', dataEsame: '2026-12-14', pesoEsameKg: 80, altezzaEsameCm: 178, rzOhm: 452, xcOhm: 55, angoloFase: 6.9, massaGrassaKg: 16, massaMagraKg: 64,
  massaMuscoloScheletricaKg: null, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7, metabolismoBasaleKcal: 1740,
  tessutoMagroBracciaKg: null, tessutoMagroGambeKg: null, idratazionePerc: null, indiceNutrizionale: null,
}
const plicometria = (perc: number) => ({ protocollo: 'JACKSON_POLLOCK_3', percentualeGrassoCorporeo: perc, massaGrassaKg: 15, massaMagraKg: 65, fmi: 5, ffmi: 20,
  plicaPettoraleMm: 14, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null, plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null }) as unknown as Plicometria

function visita(id: string, dataVisita: string, altro: Partial<Visita> = {}): Visita {
  return {
    id, dataVisita, altezzaCm: 178, pesoKg: 80, bmi: 25.2, whr: null, whtr: null, mamcCm: null,
    circonferenze: {
      vitaCm: null, fianchiCm: null, addomeCm: null, braccioRilassatoCm: null, cosciaCm: null, polpaccioCm: null, toraceCm: null, braccioContrattoCm: null,
      braccioRilassatoDominanteCm: null, braccioContrattoDominanteCm: null, cosciaDominanteCm: null, polpaccioDominanteCm: null,
    },
    parteDominante: null, note: null, obiettivo: 'MANTENIMENTO', plicometria: null, bia: null, tdee: null, ...altro,
  }
}

let wrapper: VueWrapper
async function monta(id: string, visite: Visita[], p = paziente()) {
  vi.mocked(pazientiApi.dettaglio).mockResolvedValue(p)
  vi.mocked(pazientiApi.visite).mockResolvedValue(visite)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: vuoto },
      ...NOMI.map((name) => ({ path: `/${name}`, name, component: vuoto })),
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: vuoto },
      { path: '/pazienti/:id/visite/:visitaId', name: 'visita-dettaglio', component: VisitaDettaglioView },
      { path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: vuoto },
    ],
  })
  await router.push(`/pazienti/p1/visite/${id}`)
  wrapper = mount(VisitaDettaglioView, { attachTo: document.body, global: { plugins: [router, createTestingPinia()] } })
  await flushPromises()
  return router
}
const c = (nome: string) => wrapper.find(`[data-test="${nome}"]`)

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
})
afterEach(() => wrapper.unmount())

describe('VisitaDettaglioView', () => {
  it('con soli peso e altezza non mostra sezioni vuote né differenze', async () => {
    await monta('v1', [visita('v1', '2026-12-14')])
    expect(wrapper.get('h1').text()).toBe('Visita del 14 dicembre 2026')
    expect(c('visita-indicatori').text()).toContain('80,00 kg')
    expect(c('visita-indicatori').text()).not.toMatch(/dal|Massa grassa|Angolo/)
    for (const sezione of ['visita-note', 'visita-fabbisogno', 'visita-bia', 'visita-misure']) expect(c(sezione).exists()).toBe(false)
    expect(wrapper.text()).not.toMatch(/Nessuna (BIA|plicometria|circonferenza)/)
    expect(c('visita-precedente').attributes('disabled')).toBeDefined()
    expect(c('visita-successiva').attributes('disabled')).toBeDefined()
  })

  it('mostra note, fabbisogno con la sua origine, BIA e misure', async () => {
    await monta('v1', [visita('v1', '2026-12-14', { note: 'Dorme meglio', bia: BIA, plicometria: plicometria(19.1), tdee: { bmrKcal: 1740, tdeeKcal: 2610.4, formula: 'BODYGRAM' } })])
    expect(c('visita-note').text()).toBe('Dorme meglio')
    expect(c('visita-fabbisogno').text()).toContain('2610 kcal')
    expect(c('visita-fabbisogno').text()).toContain('dal metabolismo basale di BodyGram (1740 kcal)')
    expect(c('visita-bia').text()).toContain('Acqua intracellulare')
    expect(c('visita-misure').get('h2').text()).toBe('Plicometria')
    expect(wrapper.text()).not.toContain('Nessuna circonferenza')
  })

  it('scrive le differenze dalla visita precedente, la massa grassa solo con lo stesso metodo', async () => {
    const visite = [
      visita('v1', '2026-10-11', { pesoKg: 82.5, bia: { ...BIA, angoloFase: 6.4 } }),
      visita('v2', '2026-11-10', { pesoKg: 81, plicometria: plicometria(20) }),
      visita('v3', '2026-12-14', { pesoKg: 80, plicometria: plicometria(19.1), bia: BIA }),
    ]
    const router = await monta('v3', visite)
    expect(c('visita-indicatori').text()).toContain('−1,00 kg dal 10 nov')
    expect(c('visita-indicatori').text()).toContain('−0,90 pt dal 10 nov')
    expect(c('indicatore-angolo').text()).not.toContain('dal')

    await router.push('/pazienti/p1/visite/v2')
    await flushPromises()
    expect(wrapper.get('h1').text()).toBe('Visita del 10 novembre 2026')
    expect(c('visita-indicatori').text()).toContain('−1,50 kg dall\'11 ott')
    expect(c('indicatore-grasso').text()).toContain('plicometria')
    expect(c('indicatore-grasso').text()).not.toContain('dall')
    expect(pazientiApi.visite).toHaveBeenCalledTimes(1)
  })

  it('sotto ogni valore della BIA scrive la differenza dall’esame prima, anche se in mezzo c’è una visita senza', async () => {
    await monta('v3', [
      visita('v1', '2026-10-11', { bia: { ...BIA, massaGrassaKg: 16.8, acquaExtracellulareL: null, metabolismoBasaleKcal: 1700.4, idratazionePerc: 73 } }),
      visita('v2', '2026-11-10'),
      visita('v3', '2026-12-14', { bia: { ...BIA, idratazionePerc: 73.5 } }),
    ])
    const differenza = (nome: string) => wrapper.findAll('[data-test="visita-bia"] dl > div').find((d) => d.find('dt').text() === nome)!.find('[data-test="bia-differenza"]')
    expect(c('bia-confronto').text()).toBe('Sotto ogni valore, la differenza dall\'11 ott')
    expect(differenza('Massa grassa').text()).toBe('−0,8 kg')
    expect(differenza('Massa magra').text()).toBe('invariata')
    expect(differenza('Metabolismo basale').text()).toBe('+40 kcal')
    expect(differenza('Idratazione tissutale').text()).toBe('+0,5 pt')
    // Manca in uno dei due esami: nessun confronto.
    expect(differenza('Acqua extracellulare').exists()).toBe(false)
  })

  it('al primo esame la BIA non ha differenze', async () => {
    await monta('v1', [visita('v1', '2026-12-14', { bia: BIA })])
    expect(c('bia-confronto').exists()).toBe(false)
    expect(c('bia-differenza').exists()).toBe(false)
  })

  it('due visite nello stesso giorno seguono l’ordine dell’elenco', async () => {
    await monta('b', [visita('a', '2026-12-14'), visita('b', '2026-12-14'), visita('c', '2026-12-14')])
    expect(c('visita-precedente').attributes('href')).toBe('/pazienti/p1/visite/a')
    expect(c('visita-successiva').attributes('href')).toBe('/pazienti/p1/visite/c')
  })

  it('con il paziente archiviato non si modifica né si elimina', async () => {
    await monta('v1', [visita('v1', '2026-12-14')], paziente({ archiviato: true }))
    expect(c('visita-modifica').exists()).toBe(false)
    expect(c('visita-altre-azioni').exists()).toBe(false)
  })

  it('«Modifica visita» dice al form di tornare qui', async () => {
    await monta('v1', [visita('v1', '2026-12-14')])
    expect(c('visita-modifica').attributes('href')).toBe('/pazienti/p1/visite/v1/modifica?da=visita')
  })

  it('elimina dopo la conferma e torna alla scheda; se fallisce resta qui', async () => {
    const router = await monta('v1', [visita('v1', '2026-12-14')])
    const elimina = async () => {
      await c('visita-altre-azioni').trigger('keydown', { key: 'Enter' })
      await flushPromises()
      document.querySelector<HTMLElement>('[data-test="visita-elimina"]')!.click()
      await flushPromises()
      expect(document.body.textContent).toContain('Eliminare la visita del 14 dic 2026?')
      document.querySelector<HTMLElement>('[data-test="elimina-visita-conferma"]')!.click()
      await flushPromises()
    }
    vi.mocked(pazientiApi.eliminaVisita).mockRejectedValueOnce(new Error())
    await elimina()
    expect(toast.error).toHaveBeenCalled()
    expect(router.currentRoute.value.name).toBe('visita-dettaglio')

    vi.mocked(pazientiApi.eliminaVisita).mockResolvedValueOnce(undefined)
    await elimina()
    expect(pazientiApi.eliminaVisita).toHaveBeenLastCalledWith('p1', 'v1')
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/p1?sezione=storico')
  })

  it('dice se la visita non esiste', async () => {
    await monta('x', [visita('v1', '2026-12-14')])
    expect(wrapper.text()).toContain('Visita non trovata')
  })

  it('dopo un errore di caricamento permette di riprovare', async () => {
    vi.mocked(pazientiApi.dettaglio).mockRejectedValueOnce(new ApiError(500, 'x'))
    await monta('v1', [visita('v1', '2026-12-14')])
    expect(wrapper.find('h1').exists()).toBe(false)
    await wrapper.findAll('button').find((b) => b.text().includes('Riprova'))!.trigger('click')
    await flushPromises()
    expect(wrapper.get('h1').text()).toBe('Visita del 14 dicembre 2026')
  })

  describe('interruttore delle differenze', () => {
    const visite = [
      visita('v1', '2026-10-11', { pesoKg: 82.5, bia: { ...BIA, massaGrassaKg: 16.8 } }),
      visita('v2', '2026-12-14', { bia: BIA }),
    ]
    const interruttore = () => c('visita-differenze')

    it('acceso all’inizio; spento toglie tutte le differenze ma non i valori né il grafico, e se lo ricorda', async () => {
      await monta('v2', visite)
      expect(interruttore().attributes('aria-checked')).toBe('true')
      expect(c('visita-indicatori').text()).toContain('−2,50 kg dall\'11 ott')
      expect(c('bia-differenza').exists()).toBe(true)
      expect(c('bia-letto').text()).toContain('differenze')

      await interruttore().trigger('click')
      expect(c('visita-indicatori').text()).toContain('80,00 kg')
      expect(c('visita-indicatori').text()).not.toContain('dall')
      for (const nome of ['bia-differenza', 'bia-confronto']) expect(c(nome).exists()).toBe(false)
      expect(c('bia-grafico').exists()).toBe(true)
      expect(c('bia-letto').text()).not.toMatch(/differenze|invariata|[+−]/)

      wrapper.unmount()
      await monta('v2', visite)
      expect(interruttore().attributes('aria-checked')).toBe('false')
      expect(c('visita-indicatori').text()).not.toContain('dall')
    })

    it('con un valore non valido nel browser parte acceso', async () => {
      localStorage.setItem('hexis.visita.differenze', 'abc')
      await monta('v2', visite)
      expect(interruttore().attributes('aria-checked')).toBe('true')
    })

    it('non c’è senza niente da confrontare', async () => {
      await monta('v1', visite)
      expect(interruttore().exists()).toBe(false)
    })
  })

  it('mostra l’altezza, per accorgersi di un valore sbagliato', async () => {
    await monta('v1', [visita('v1', '2026-12-14', { altezzaCm: 107 })])
    expect(wrapper.get('header.\\@container').text()).toContain('Altezza: 107 cm')
  })

  it('«Nuovo piano» solo sull’ultima visita di un paziente non archiviato', async () => {
    const visite = [visita('v1', '2026-11-10'), visita('v2', '2026-12-14')]
    const router = await monta('v2', visite)
    expect(c('visita-nuovo-piano').attributes('href')).toBe('/piani-alimentari/nuovo?pazienteId=p1')
    await router.push('/pazienti/p1/visite/v1')
    await flushPromises()
    expect(c('visita-nuovo-piano').exists()).toBe(false)
    wrapper.unmount()
    await monta('v2', visite, paziente({ archiviato: true }))
    expect(c('visita-nuovo-piano').exists()).toBe(false)
  })

  it('con due visite nello stesso giorno non ripete la data di questa', async () => {
    await monta('v2', [visita('v1', '2026-12-14', { pesoKg: 80.5, bia: BIA }), visita('v2', '2026-12-14', { bia: { ...BIA, massaGrassaKg: 15 } })])
    expect(c('visita-indicatori').text()).toContain('−0,50 kg dalla visita prima')
    expect(c('bia-confronto').text()).toBe('Sotto ogni valore, la differenza dall\'esame prima')
    expect(c('bia-letto').text()).toContain('differenze dall\'esame prima')
    expect(c('visita-precedente').text()).toBe('Precedente')
    expect(wrapper.text()).not.toContain('dal 14 dic')
  })

  it('l’interruttore parla di visite precedenti: la BIA può confrontarsi con una più vecchia', async () => {
    await monta('v2', [visita('v1', '2026-11-10'), visita('v2', '2026-12-14')])
    expect(wrapper.get('label[for="visita-differenze"]').text()).toBe('Differenze dalle visite precedenti')
  })
})
