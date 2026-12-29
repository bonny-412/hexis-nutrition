import { describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createRouter, createMemoryHistory } from 'vue-router'
import { toast } from 'vue-sonner'
import PazienteTabStoricoVisite from './PazienteTabStoricoVisite.vue'
import * as pazientiApi from '@/api/pazienti'
import type { Visita, VisitaStorico } from '@/api/pazienti'

vi.mock('@/api/pazienti', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/pazienti')>()),
  eliminaVisita: vi.fn(),
  storicoVisite: vi.fn(),
}))
vi.mock('vue-sonner', () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

function creaRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: { template: '<div/>' } }],
  })
}

function visita(overrides: Partial<Visita> = {}): Visita {
  return {
    id: '1',
    dataVisita: '2026-01-01',
    altezzaCm: 178,
    pesoKg: 80,
    bmi: 25.2,
    whr: null,
    whtr: null,
    mamcCm: null,
    circonferenze: {
      vitaCm: null, fianchiCm: null, addomeCm: null, braccioRilassatoCm: null, cosciaCm: null,
      polpaccioCm: null, toraceCm: null, braccioContrattoCm: null, braccioRilassatoDominanteCm: null, braccioContrattoDominanteCm: null, cosciaDominanteCm: null, polpaccioDominanteCm: null,
    },
    parteDominante: null,
    note: null,
    obiettivo: 'MANTENIMENTO',
    plicometria: null,
    bia: null, tdee: null,
    ...overrides,
  }
}

const BIA: NonNullable<Visita['bia']> = {
  origine: 'CSV', dataEsame: '2026-06-01', pesoEsameKg: 80, altezzaEsameCm: 178, rzOhm: 452, xcOhm: 55, angoloFase: 6.9, massaGrassaKg: 16, massaMagraKg: 64,
  massaMuscoloScheletricaKg: null, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7, metabolismoBasaleKcal: 1740,
  tessutoMagroBracciaKg: null, tessutoMagroGambeKg: null, idratazionePerc: null, indiceNutrizionale: null,
}

function riga(v: Visita, posizione: number, deltaPesoKg: number | null = null, deltaPercentualeGrasso: number | null = null): VisitaStorico {
  return { visita: v, posizione, deltaPesoKg, deltaPercentualeGrasso }
}

async function monta(
  righe: VisitaStorico[],
  props: Partial<{ archiviato: boolean; totale: number }> = {},
  attachTo?: HTMLElement,
) {
  vi.mocked(pazientiApi.storicoVisite).mockResolvedValue({
    contenuto: righe, paginaCorrente: 0, dimensionePagina: 5, totaleElementi: props.totale ?? righe.length, totalePagine: 1,
  })
  const router = creaRouter()
  router.push('/')
  const wrapper = mount(PazienteTabStoricoVisite, {
    props: { pazienteId: 'p1', archiviato: props.archiviato ?? false },
    global: { plugins: [router] },
    attachTo,
  })
  await flushPromises()
  return wrapper
}

describe('PazienteTabStoricoVisite', () => {
  it('mostra un errore se lo storico non si è caricato', async () => {
    vi.mocked(pazientiApi.storicoVisite).mockRejectedValue(new Error('rete'))
    const wrapper = mount(PazienteTabStoricoVisite, { props: { pazienteId: 'p1', archiviato: false }, global: { plugins: [creaRouter()] } })
    await flushPromises()
    expect(wrapper.text()).toContain('Non è stato possibile caricare l\'elenco delle visite.')
  })

  it('mostra uno skeleton mentre le visite sono in caricamento', async () => {
    vi.mocked(pazientiApi.storicoVisite).mockReturnValue(new Promise(() => {}))
    const wrapper = mount(PazienteTabStoricoVisite, { props: { pazienteId: 'p1', archiviato: false }, global: { plugins: [creaRouter()] } })
    expect(wrapper.findAll('[data-test="storico-skeleton"]').length).toBeGreaterThan(0)
  })

  it('mostra un messaggio quando non ci sono visite', async () => {
    const wrapper = await monta([])
    expect(wrapper.text()).toContain('Nessuna visita registrata')
    expect(wrapper.text()).toContain('Lo storico è vuoto. Registra la prima visita per iniziare a documentare il percorso del paziente.')
    expect(wrapper.find('[data-test="storico-prima-visita"]').exists()).toBe(true)
  })

  it('elenca le visite dalla più recente, con obiettivo e delta rispetto alla precedente', async () => {
    const wrapper = await monta([
      riga(visita({ id: 'v2', dataVisita: '2026-08-01', pesoKg: 77.5, bmi: 24.4, obiettivo: 'MANTENIMENTO' }), 0, -2.5),
      riga(visita({ id: 'v1', dataVisita: '2026-06-01', pesoKg: 80, bmi: 25.2, obiettivo: 'DIMAGRIMENTO' }), 1),
    ])

    const testo = wrapper.text()
    expect(testo.indexOf('01 ago 2026')).toBeLessThan(testo.indexOf('01 giu 2026'))
    expect(testo).toContain('Più recente')
    expect(testo).toContain('Mantenimento')
    expect(testo).toContain('77,50')
    expect(testo).toContain('2,50 kg')
  })

  it('apre di default la visita più recente, mostrando note, BIA, plicometria e circonferenze', async () => {
    const wrapper = await monta([
      riga(visita({
        id: 'v1',
        parteDominante: null,
        note: 'Prima visita, nessuna allergia nota.',
        plicometria: {
          protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
          plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
          plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
          percentualeGrassoCorporeo: 18.2, massaGrassaKg: 14.1, massaMagraKg: 63.4, fmi: 4.4, ffmi: 20.1,
        },
        circonferenze: {
          vitaCm: 84, fianchiCm: null, addomeCm: null, braccioRilassatoCm: null, cosciaCm: null,
          polpaccioCm: null, toraceCm: null, braccioContrattoCm: null, braccioRilassatoDominanteCm: null, braccioContrattoDominanteCm: null, cosciaDominanteCm: null, polpaccioDominanteCm: null,
        },
      }), 0),
    ])

    const dettaglio = wrapper.get('[data-test="storico-dettaglio"]')
    expect(dettaglio.text()).toContain('Prima visita, nessuna allergia nota.')
    expect(dettaglio.text()).toContain('Composizione')
    expect(dettaglio.text()).toContain('Nessuna BIA registrata.')
    expect(dettaglio.text()).toContain('Dalla plicometria')
    expect(dettaglio.text()).toContain('18,20%')
    expect(dettaglio.text()).toContain('Circonferenze')
    expect(dettaglio.text()).toContain('84,0 cm')

    await wrapper.get('[data-test="storico-riga"]').trigger('click')
    expect(wrapper.find('[data-test="storico-dettaglio"]').exists()).toBe(false)

    await wrapper.get('[data-test="storico-riga"]').trigger('click')
    expect(wrapper.find('[data-test="storico-dettaglio"]').exists()).toBe(true)
  })

  it('apre di default la visita più recente tra più visite, e chiude quella aperta quando se ne apre un\'altra', async () => {
    const wrapper = await monta([
      riga(visita({ id: 'v2', dataVisita: '2026-08-01' }), 0),
      riga(visita({ id: 'v1', dataVisita: '2026-06-01' }), 1),
    ])

    const righe = wrapper.findAll('[data-test="storico-riga"]')
    expect(righe).toHaveLength(2)
    expect(wrapper.findAll('[data-test="storico-dettaglio"]')).toHaveLength(1)
    expect(righe[0].element.parentElement?.querySelector('[data-test="storico-dettaglio"]')).not.toBeNull()

    await righe[1].trigger('click')

    expect(wrapper.findAll('[data-test="storico-dettaglio"]')).toHaveLength(1)
    expect(righe[1].element.parentElement?.querySelector('[data-test="storico-dettaglio"]')).not.toBeNull()
  })

  it('mostra un messaggio se la visita non ha nessuna circonferenza registrata', async () => {
    const wrapper = await monta([riga(visita(), 0)])
    const dettaglio = wrapper.get('[data-test="storico-dettaglio"]')
    expect(dettaglio.text()).toContain('Nessuna circonferenza registrata.')
  })

  it('collega "Modifica visita" alla pagina di modifica', async () => {
    const wrapper = await monta([riga(visita({ id: 'v1' }), 0)])

    const link = wrapper.findAll('a').find((a) => a.text() === 'Modifica visita')!
    expect(link.attributes('href')).toBe('/pazienti/p1/visite/v1/modifica')
    expect(wrapper.findAll('a').find((a) => a.text() === 'Apri visita')!.attributes('href')).toBe('/pazienti/p1/visite/v1')
  })

  it('mostra un bordo evidenziato al passaggio del mouse sulla card', async () => {
    const wrapper = await monta([riga(visita(), 0)])
    const card = wrapper.get('[data-test="storico-riga"]').element.parentElement
    const haBordoHover = [...(card?.classList ?? [])].some((c) => c.startsWith('hover:border-'))
    expect(haBordoHover).toBe(true)
  })

  it('chiede conferma prima di eliminare e non chiama l\'API finché non si conferma', async () => {
    const wrapper = await monta([riga(visita({ id: 'v1', dataVisita: '2026-06-01' }), 0)], {}, document.body)

    await wrapper.get('[data-test="elimina-visita"]').trigger('click')

    expect(pazientiApi.eliminaVisita).not.toHaveBeenCalled()
    expect(document.body.textContent).toContain('Eliminare la visita del 01 giu 2026?')
    wrapper.unmount()
  })

  it('elimina la visita dopo la conferma, emette "eliminata" e mostra un toast di successo', async () => {
    vi.mocked(pazientiApi.eliminaVisita).mockResolvedValue(undefined)
    const wrapper = await monta([riga(visita({ id: 'v1' }), 0)], {}, document.body)

    await wrapper.get('[data-test="elimina-visita"]').trigger('click')
    document.querySelector<HTMLElement>('[data-test="elimina-visita-conferma"]')?.click()
    await flushPromises()

    expect(pazientiApi.eliminaVisita).toHaveBeenCalledWith('p1', 'v1')
    expect(wrapper.emitted('eliminata')).toHaveLength(1)
    expect(toast.success).toHaveBeenCalled()
    wrapper.unmount()
  })

  it('annullando la conferma non elimina la visita', async () => {
    const wrapper = await monta([riga(visita({ id: 'v1' }), 0)], {}, document.body)

    await wrapper.get('[data-test="elimina-visita"]').trigger('click')
    document.querySelector<HTMLElement>('[data-test="elimina-visita-annulla"]')?.click()
    await flushPromises()

    expect(pazientiApi.eliminaVisita).not.toHaveBeenCalled()
    expect(wrapper.emitted('eliminata')).toBeUndefined()
    wrapper.unmount()
  })

  it('mostra un toast di errore se l\'eliminazione fallisce, senza emettere "eliminata"', async () => {
    vi.mocked(pazientiApi.eliminaVisita).mockRejectedValue(new Error('errore'))
    const wrapper = await monta([riga(visita({ id: 'v1' }), 0)], {}, document.body)

    await wrapper.get('[data-test="elimina-visita"]').trigger('click')
    document.querySelector<HTMLElement>('[data-test="elimina-visita-conferma"]')?.click()
    await flushPromises()

    expect(toast.error).toHaveBeenCalled()
    expect(wrapper.emitted('eliminata')).toBeUndefined()
    wrapper.unmount()
  })

  it('nel dettaglio mostra i quattro valori principali della BIA, solo se c\'è', async () => {
    const wrapper = await monta([riga(visita({ id: 'v2', bia: BIA }), 0), riga(visita({ id: 'v1' }), 1)])
    const breve = wrapper.get('[data-test="bia-breve"]')
    expect(breve.findAll('dt').map((d) => d.text())).toEqual(['Massa grassa', 'Massa magra', 'Acqua totale', 'Angolo di fase'])
    expect(breve.text()).toContain('20,0% del peso')
    expect(wrapper.text()).not.toContain('Nessuna BIA')
    await wrapper.findAll('[data-test="storico-riga"]')[1].trigger('click')
    expect(wrapper.find('[data-test="bia-breve"]').exists()).toBe(false)
  })
})
