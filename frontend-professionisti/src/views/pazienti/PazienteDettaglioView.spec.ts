import { afterEach, describe, expect, it, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import { toast } from 'vue-sonner'
import PazienteDettaglioView from './PazienteDettaglioView.vue'
import * as pazientiApi from '@/api/pazienti'
import EliminaPazienteDialog from '@/components/pazienti/EliminaPazienteDialog.vue'
import { esportaPaziente } from '@/utils/esportaPaziente'
import * as pianiApi from '@/api/pianiAlimentari'
import { ApiError } from '@/api/client'
import type { Visita } from '@/api/pazienti'

// Questi test coprono anche inviti e stato account: si provano con l'area paziente accesa (decisione 0012).
vi.mock('@/config/funzioni', () => ({ AREA_PAZIENTE_ATTIVA: true }))
vi.mock('@/api/pazienti')
vi.mock('@/api/pianiAlimentari')
vi.mock('@/utils/esportaPaziente')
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
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: PazienteDettaglioView },
      { path: '/pazienti/:id/visite/nuova', name: 'visita-nuova', component: { template: '<div/>' } },
      { path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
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

async function montaConPaziente(pazienteOverrides: Partial<pazientiApi.Paziente> = {}) {
  vi.mocked(pazientiApi.dettaglio).mockResolvedValue({
    id: '1', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
    telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null, statoAccount: 'MAI_INVITATO', archiviato: false,
    obiettivoUltimaVisita: null, dataUltimaVisita: null,
    pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    ...pazienteOverrides,
  })
  const router = creaRouter()
  router.push('/pazienti/1')
  await router.isReady()
  const wrapper = mount(PazienteDettaglioView, {
    global: { plugins: [router, createTestingPinia()], stubs: { ChartContainer: true } },
  })
  await flushPromises()
  return wrapper
}

describe('PazienteDettaglioView', () => {
  beforeEach(() => {
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
  })

  it('mostra i dati del paziente caricato', async () => {
    const wrapper = await montaConPaziente()

    expect(wrapper.text()).toContain('Luca Verdi')
    expect(wrapper.text()).toContain('luca@example.com')
    expect(wrapper.text()).toContain('RSSMRA80A01H501U')
  })

  it('mostra i campi anagrafici aggiuntivi (telefono, età, sesso, lavoro) quando presenti', async () => {
    const wrapper = await montaConPaziente({
      telefono: '3331234567', dataNascita: '1990-05-20', sesso: 'M', lavoro: 'Impiegato', cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: 'ATTIVO',
    })

    expect(wrapper.text()).toContain('3331234567')
    expect(wrapper.text()).toContain('20/05/1990')
    expect(wrapper.text()).toContain('Maschio')
    expect(wrapper.text()).toContain('Impiegato')
    expect(wrapper.text()).toContain('Attivo')
  })

  it('mostra un trattino per i campi anagrafici assenti', async () => {
    const wrapper = await montaConPaziente()
    expect((wrapper.text().match(/—/g) ?? []).length).toBeGreaterThanOrEqual(2)
  })

  it('invita il paziente e ne aggiorna lo stato mostrato', async () => {
    vi.mocked(pazientiApi.invita).mockResolvedValue(undefined)
    const wrapper = await montaConPaziente()

    const pulsanteInvita = wrapper.findAll('button').find((b) => b.text() === 'Invita')
    await pulsanteInvita?.trigger('click')
    await flushPromises()

    expect(pazientiApi.invita).toHaveBeenCalledWith('1')
    expect(wrapper.text()).toContain('Invitato')
    expect(toast.success).toHaveBeenCalledWith('Invito inviato.')
  })

  it('mostra un errore se l\'invito fallisce e non aggiorna lo stato del paziente (nessun optimistic update)', async () => {
    vi.mocked(pazientiApi.invita).mockRejectedValue(new Error('409'))
    const wrapper = await montaConPaziente()

    const pulsanteInvita = wrapper.findAll('button').find((b) => b.text() === 'Invita')
    await pulsanteInvita?.trigger('click')
    await flushPromises()

    expect(toast.error).toHaveBeenCalledWith('Non è stato possibile inviare l\'invito.')
    expect(wrapper.findAll('button').some((b) => b.text() === 'Invita')).toBe(true)
    expect(wrapper.text()).not.toContain('Reinvia invito')
  })

  it('mostra un messaggio se il paziente non è stato trovato (404)', async () => {
    vi.mocked(pazientiApi.dettaglio).mockRejectedValue(new ApiError(404, 'Non trovato'))
    const router = creaRouter()
    router.push('/pazienti/999')
    await router.isReady()
    const wrapper = mount(PazienteDettaglioView, { global: { plugins: [router, createTestingPinia()] } })
    await flushPromises()

    expect(wrapper.text()).toContain('Paziente non trovato')
  })

  it('mostra un messaggio generico per errori diversi dal 404 (es. 500 o rete)', async () => {
    vi.mocked(pazientiApi.dettaglio).mockRejectedValue(new ApiError(500, 'Errore interno'))
    const router = creaRouter()
    router.push('/pazienti/1')
    await router.isReady()
    const wrapper = mount(PazienteDettaglioView, { global: { plugins: [router, createTestingPinia()] } })
    await flushPromises()

    expect(wrapper.text()).toContain('Non è stato possibile caricare il paziente')
  })

  it('mostra "Nessuna visita programmata" perché l\'agenda non è ancora disponibile', async () => {
    const wrapper = await montaConPaziente()
    expect(wrapper.text()).toContain('Nessuna visita programmata')
  })

  describe('statistiche rapide', () => {
    beforeEach(() => {
      vi.mocked(pazientiApi.visite).mockResolvedValue([
        visita({ id: 'v1', dataVisita: '2026-06-01', pesoKg: 80, bmi: 25.2 }),
        visita({
          id: 'v2', dataVisita: '2026-08-01', pesoKg: 77.5, bmi: 24.4,
          plicometria: {
            protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
            plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
            plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
            percentualeGrassoCorporeo: 18.2, massaGrassaKg: 14.1, massaMagraKg: 63.4, fmi: 4.4, ffmi: 20.1,
          },
        }),
      ])
    })

    it('mostra peso, bmi, massa grassa e massa magra dell\'ultima visita con il delta rispetto alla precedente', async () => {
      const wrapper = await montaConPaziente()

      expect(wrapper.text()).toContain('Peso attuale')
      expect(wrapper.text()).toContain('77,50 kg')
      expect(wrapper.text()).toContain('2,50 kg vs prec.')
      expect(wrapper.text()).toContain('BMI')
      expect(wrapper.text()).toContain('24,4')
      expect(wrapper.text()).toContain('Massa grassa')
      expect(wrapper.text()).toContain('18,20%')
      expect(wrapper.text()).toContain('Massa magra')
      expect(wrapper.text()).toContain('63,40 kg')
    })

    it('mostra l\'obiettivo dell\'ultima visita e la data della prima visita nel sottotitolo', async () => {
      const wrapper = await montaConPaziente()
      expect(wrapper.text()).toContain('Obiettivo attuale: Mantenimento')
      expect(wrapper.text()).toContain('paziente dal 01 giu 2026')
    })
  })

  describe('data di massa grassa e massa magra', () => {
    const plicometria: NonNullable<Visita['plicometria']> = {
      protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
      plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
      plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
      percentualeGrassoCorporeo: 18.2, massaGrassaKg: 14.1, massaMagraKg: 63.4, fmi: 4.4, ffmi: 20.1,
    }

    it('se il valore non viene dall\'ultima visita ne mostra la data', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue([
        visita({ id: 'v1', dataVisita: '2026-06-01', plicometria }),
        visita({ id: 'v2', dataVisita: '2026-08-01' }),
      ])
      const wrapper = await montaConPaziente()

      expect(wrapper.find('[data-test="data-massa-grassa"]').text()).toContain('01 giu 2026')
      expect(wrapper.find('[data-test="data-massa-magra"]').text()).toContain('01 giu 2026')
    })

    it('con due visite nello stesso giorno mostra la data se l\'ultima non ha la plicometria', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue([
        visita({ id: 'v1', dataVisita: '2026-08-01', plicometria }),
        visita({ id: 'v2', dataVisita: '2026-08-01' }),
      ])
      const wrapper = await montaConPaziente()

      expect(wrapper.find('[data-test="data-massa-grassa"]').text()).toContain('01 ago 2026')
    })

    it('se il valore viene dall\'ultima visita non mostra la data', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue([
        visita({ id: 'v1', dataVisita: '2026-06-01' }),
        visita({ id: 'v2', dataVisita: '2026-08-01', plicometria }),
      ])
      const wrapper = await montaConPaziente()

      expect(wrapper.text()).toContain('Massa grassa')
      expect(wrapper.find('[data-test="data-massa-grassa"]').exists()).toBe(false)
      expect(wrapper.find('[data-test="data-massa-magra"]').exists()).toBe(false)
    })
  })

  it('tra gli indicatori Peso e BMI restano sempre, massa grassa e magra solo se hanno un valore', async () => {
    vi.mocked(pazientiApi.visite).mockResolvedValue([visita()])
    const wrapper = await montaConPaziente()

    expect(wrapper.text()).toContain('Peso attuale')
    expect(wrapper.text()).toContain('BMI')
    expect(wrapper.text()).not.toContain('Massa grassa')
    expect(wrapper.text()).not.toContain('Massa magra')
  })

  it('mostra un errore per le statistiche se lo storico visite non si carica, senza bloccare l\'anagrafica', async () => {
    vi.mocked(pazientiApi.visite).mockRejectedValue(new Error('500'))
    const wrapper = await montaConPaziente()

    expect(wrapper.text()).toContain('Luca Verdi')
    expect(wrapper.text()).toContain('Non è stato possibile caricare i dati clinici del paziente.')
    expect(wrapper.text()).not.toContain('Peso attuale')
  })

  describe('sezione clinica a tab', () => {
    const dueVisite = () => [
      visita({ id: 'v1', dataVisita: '2026-06-01', pesoKg: 80, bmi: 25.2 }),
      visita({ id: 'v2', dataVisita: '2026-08-15', pesoKg: 77.5, bmi: 24.4 }),
    ]

    const mockStorico = () => {
      const visiteDecrescenti = dueVisite().reverse()
      vi.mocked(pazientiApi.storicoVisite).mockResolvedValue({
        contenuto: visiteDecrescenti.map((v, posizione) => ({ visita: v, posizione, deltaPesoKg: null, deltaPercentualeGrasso: null })),
        paginaCorrente: 0, dimensionePagina: 5, totaleElementi: visiteDecrescenti.length, totalePagine: 1,
      })
    }

    it('mostra di default il tab Panoramica con l\'andamento', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue(dueVisite())
      const wrapper = await montaConPaziente()

      expect(wrapper.text()).toContain('Peso')
      expect(wrapper.text()).toContain('BMI')
      expect(wrapper.text()).not.toContain('Nessuna visita registrata.')
    })

    it('passa al tab Storico visite e mostra le visite dalla più recente', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue(dueVisite())
      mockStorico()
      const wrapper = await montaConPaziente()

      const tabStorico = wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Storico visite')
      await tabStorico?.trigger('keydown', { key: 'Enter' })
      await flushPromises()

      const righe = wrapper.findAll('[data-test="storico-riga"]')
      expect(righe).toHaveLength(2)
      expect(righe[0].text()).toContain('15 ago 2026')
      expect(righe[1].text()).toContain('01 giu 2026')
    })

    it('passa al tab Confronto visite e mostra la tabella comparativa', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue(dueVisite())
      const wrapper = await montaConPaziente()

      const tabConfronto = wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Confronto visite')
      await tabConfronto?.trigger('keydown', { key: 'Enter' })

      // Nessuna circonferenza registrata in questa fixture: la sezione resta nascosta, non mostrata vuota.
      expect(wrapper.text()).not.toContain('Circonferenze')
      expect(wrapper.text()).toContain('Obiettivo')
      expect(wrapper.text()).toContain('Variazione')
    })

    it('passa al tab Piani alimentari e mostra lo stato vuoto se il paziente non ha piani', async () => {
      vi.mocked(pianiApi.cerca).mockResolvedValue({ contenuto: [], paginaCorrente: 0, dimensionePagina: 100, totaleElementi: 0, totalePagine: 0 })
      const wrapper = await montaConPaziente()

      const tabPiani = wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Piani alimentari')
      await tabPiani?.trigger('keydown', { key: 'Enter' })

      await flushPromises()

      expect(wrapper.text()).toContain('Nessun piano attivo')
    })

    it('sotto i 1024 px le quattro sezioni sono in vista con il nome per esteso, e si cambia da lì', async () => {
      vi.mocked(pazientiApi.visite).mockResolvedValue(dueVisite())
      mockStorico()
      const wrapper = await montaConPaziente()

      const linguette = wrapper.findAll('[role="tab"]')
      expect(linguette.map((l) => l.text())).toEqual(['Panoramica', 'Storico visite', 'Confronto visite', 'Piani alimentari'])
      await linguette[1]!.trigger('keydown', { key: 'Enter' })
      await flushPromises()

      expect(wrapper.findAll('[data-test="storico-riga"]')).toHaveLength(2)
    })
  })

  describe('ritorno dall\'agenda e fuoco', () => {
    afterEach(() => {
      window.history.replaceState(null, '')
      document.body.innerHTML = ''
    })

    async function montaNelDocumento(overrides: Partial<pazientiApi.Paziente> = {}) {
      const base = await montaConPaziente(overrides)
      base.unmount()
      const router = creaRouter()
      await router.push('/pazienti/1')
      const wrapper = mount(PazienteDettaglioView, {
        attachTo: document.body, global: { plugins: [router, createTestingPinia()], stubs: { ChartContainer: true } },
      })
      await flushPromises()
      return wrapper
    }

    it('i link per un nuovo appuntamento chiedono all\'agenda di tornare qui', async () => {
      const wrapper = await montaConPaziente()
      const verso = wrapper.findAll('a[href^="/agenda?nuovo"]').map((a) => a.attributes('href'))
      expect(verso.length).toBeGreaterThan(0)
      expect(new Set(verso)).toEqual(new Set(['/agenda?nuovo=visita&pazienteId=1&ritorno=scheda']))
    })

    it('tornando dall\'agenda il fuoco va al nome del paziente; aprendo la scheda da altrove no', async () => {
      const normale = await montaNelDocumento()
      expect(document.activeElement).toBe(document.body)
      normale.unmount()

      window.history.replaceState({ forward: '/agenda?data=2026-12-28' }, '')
      const wrapper = await montaNelDocumento()
      expect(document.activeElement).toBe(wrapper.get('h1').element)
      wrapper.unmount()
    })

    it('dopo il ripristino, che toglie il pulsante premuto, il fuoco va al nome', async () => {
      vi.mocked(pazientiApi.deArchivia).mockResolvedValue(undefined)
      const wrapper = await montaNelDocumento({ archiviato: true })
      const premi = (dove: ParentNode) =>
        Array.from(dove.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Ripristina paziente')!.click()
      premi(wrapper.element.parentElement!)
      await flushPromises()
      premi(document.querySelector('[role="alertdialog"]')!)
      await flushPromises()
      expect(pazientiApi.deArchivia).toHaveBeenCalledWith('1')
      await vi.waitFor(() => expect(document.activeElement).toBe(wrapper.get('h1').element))
      wrapper.unmount()
    })

    it('un nome lungo va a capo da solo, senza spostare la matita', async () => {
      const wrapper = await montaConPaziente()
      const titolo = wrapper.get('h1')
      expect(titolo.classes()).toEqual(expect.arrayContaining(['min-w-0', 'wrap-break-word']))
      expect(titolo.element.parentElement!.className).not.toContain('flex-wrap')
      expect(wrapper.get('[aria-label="Modifica dati anagrafici"]').classes()).toContain('shrink-0')
    })
  })

  describe('esporta ed elimina', () => {
    async function apriMenu(wrapper: Awaited<ReturnType<typeof montaConPaziente>>) {
      await wrapper.find('[data-test="paziente-altre-azioni"]').trigger('click')
      await flushPromises()
    }
    const voce = (nome: string) => document.querySelector<HTMLElement>(`[data-test="${nome}"]`)

    it.each([false, true])('archiviato %s: esporta sempre, elimina solo se archiviato', async (archiviato) => {
      const wrapper = await montaConPaziente({ archiviato })
      await flushPromises()
      await apriMenu(wrapper)
      expect(voce('paziente-elimina') !== null).toBe(archiviato)
      voce('paziente-esporta')!.click()
      await flushPromises()
      expect(esportaPaziente).toHaveBeenCalledWith('1')
      wrapper.unmount()
    })

    it('dopo l\'eliminazione va agli archiviati, senza lasciare la scheda nella cronologia', async () => {
      const wrapper = await montaConPaziente({ archiviato: true })
      await flushPromises()
      const router = wrapper.vm.$router
      const replace = vi.spyOn(router, 'replace')
      wrapper.findComponent(EliminaPazienteDialog).vm.$emit('eliminato')
      await flushPromises()
      expect(replace).toHaveBeenCalledWith('/pazienti?archiviati=1')
      wrapper.unmount()
    })
  })
})
