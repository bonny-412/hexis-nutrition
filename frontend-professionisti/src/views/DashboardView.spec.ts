import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import DashboardView from './DashboardView.vue'
import DaFareCard from '@/components/dashboard/DaFareCard.vue'
import ArchiviatiCard from '@/components/dashboard/ArchiviatiCard.vue'
import EliminaPazienteDialog from '@/components/pazienti/EliminaPazienteDialog.vue'
import * as pazientiApi from '@/api/pazienti'
import { ApiError } from '@/api/client'
import { toast } from 'vue-sonner'
import * as agendaApi from '@/api/agenda'
import * as pianiApi from '@/api/pianiAlimentari'
import { aggiungiGiorni, inizioSettimana, oggiIso } from '@/utils/agenda'

// Questi test coprono anche inviti e stato account: si provano con l'area paziente accesa (decisione 0012).
vi.mock('@/config/funzioni', () => ({ AREA_PAZIENTE_ATTIVA: true }))
vi.mock('@/api/pazienti')
vi.mock('@/api/agenda')
vi.mock('@/api/pianiAlimentari')

// L'orologio di `useAdesso` è condiviso: si ferma (e riparte con i timer finti) solo se le viste vengono smontate.
enableAutoUnmount(afterEach)
beforeEach(() => { vi.mocked(pazientiApi.archiviatiDaRivedere).mockReset().mockResolvedValue([]) })

function creaRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: DashboardView },
      { path: '/agenda', name: 'agenda', component: { template: '<div/>' } },
      { path: '/pazienti', name: 'pazienti', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
}

describe('DashboardView', () => {
  it('nella card «Piani» apre la prima linguetta con qualcosa e si cambia da tastiera', async () => {
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DaFareCard, {
      props: {
        oggi: '2026-11-25',
        fineFinestraScadenze: '2026-12-02',
        tuttoFallito: false,
        daConcludere: { voci: [], totale: 0 },
        senzaPiano: { voci: [], totale: 0 },
        senzaPianoDa: '2026-09-26',
        inScadenza: { voci: [], totale: 0 },
        bozze: { voci: [{
          id: 'bozza-1', nome: 'Piano di prova', pazienteNomeCompleto: 'Paziente di prova',
          pazienteNome: 'Paziente', pazienteCognome: 'di prova', pazienteEmail: null, stato: 'BOZZA', obiettivoKcal: null,
          modalita: 'PASTI', dataInizio: '2026-11-25', dataFine: null,
        }], totale: 2 },
        maiInvitati: { voci: [], totale: 0 },
      },
      global: { plugins: [router] },
    })
    const [senzaPiano, scadenze, bozze] = wrapper.findAll('[role="tab"]')
    expect(bozze?.text()).toContain('2')
    expect(bozze?.attributes('aria-selected')).toBe('true')
    expect(wrapper.text()).toContain('Piano di prova')
    expect(wrapper.get('a[href="/piani-alimentari?stato=BOZZA"]').text()).toContain('Vedi tutti')

    await scadenze?.trigger('keydown', { key: 'Enter' })
    expect(scadenze?.attributes('aria-selected')).toBe('true')
    expect(senzaPiano?.attributes('aria-selected')).toBe('false')
    expect(wrapper.text()).toContain('Nessun piano in scadenza.')
    expect(wrapper.text()).not.toContain('Piano di prova')
    wrapper.unmount()
  })

  describe('Da fare: senza piano e Riprova', () => {
    const vuoto = { voci: [], totale: 0 }
    const props = {
      oggi: '2026-12-28', fineFinestraScadenze: '2027-01-04', senzaPianoDa: '2026-10-29',
      daConcludere: vuoto, senzaPiano: vuoto, inScadenza: vuoto, bozze: vuoto, maiInvitati: vuoto, tuttoFallito: false,
    }
    async function montaCard(parziale: object) {
      const router = creaRouter()
      await router.push('/')
      return mount(DaFareCard, { props: { ...props, ...parziale } as never, attachTo: document.body, global: { plugins: [router] } })
    }

    const titoli = (w: VueWrapper) => w.findAll('h2').map((t) => t.text())
    const visita = (id: string) => ({ id, tipo: 'VISITA_STUDIO', data: '2026-12-27', oraInizio: '09:00', pazienteId: id, pazienteNome: 'Anna', pazienteCognome: id })
    const visite = { voci: ['a', 'b', 'c', 'd'].map(visita), totale: 4 }
    const bozze = { voci: [{ id: 'b1', nome: 'Bozza di prova', pazienteNomeCompleto: 'Sara Conti' }], totale: 1 }
    const fallito = { voci: null, totale: 0 }

    it('visite e piani hanno ciascuno la sua card, che c’è solo se serve', async () => {
      const wrapper = await montaCard({ daConcludere: visite, bozze })
      expect(titoli(wrapper)).toEqual(['Visite da concludere', 'Piani'])
      expect(wrapper.findAll('[role="tab"]').map((t) => t.text().replace(/\d+$/, '').trim())).toEqual(['Senza piano', 'Scadenze', 'Bozze'])
      await wrapper.setProps({ bozze: vuoto } as never)
      expect(titoli(wrapper)).toEqual(['Visite da concludere'])
      await wrapper.setProps({ daConcludere: vuoto, bozze } as never)
      expect(titoli(wrapper)).toEqual(['Piani'])
    })

    it('le visite da concludere sono contate, tre in vista e poi tutte', async () => {
      const wrapper = await montaCard({ daConcludere: visite })
      const card = wrapper.get('[data-test="da-fare-visite"]')
      expect(card.get('header').text()).toContain('4')
      expect(card.text()).toContain('Ieri alle 09:00')
      expect(card.findAll('[data-test="da-fare-avvia-visita"]')).toHaveLength(3)
      await card.get('[data-test="da-fare-visite-tutte"]').trigger('click')
      expect(card.findAll('[data-test="da-fare-avvia-visita"]')).toHaveLength(4)
    })

    it('senza visite né piani resta solo «Niente in sospeso»', async () => {
      const wrapper = await montaCard({})
      expect(titoli(wrapper)).toEqual(['Da fare'])
      expect(wrapper.text()).toContain('Niente in sospeso')
    })

    it('un caricamento fallito non passa per «Niente in sospeso»: la sua card lo dice, con Riprova', async () => {
      const visiteFallite = await montaCard({ daConcludere: fallito })
      expect(titoli(visiteFallite)).toEqual(['Visite da concludere'])
      expect(visiteFallite.text()).toContain('Non è stato possibile caricare le visite da concludere.')
      await visiteFallite.get('[data-test="da-fare-riprova"]').trigger('click')
      expect(visiteFallite.emitted('riprova')).toHaveLength(1)

      const pianiFalliti = await montaCard({ inScadenza: fallito })
      expect(titoli(pianiFalliti)).toEqual(['Piani'])
      await pianiFalliti.get('[data-test="da-fare-riprova"]').trigger('click')
      expect(pianiFalliti.emitted('riprova')).toHaveLength(1)
    })

    it('gli inviti, quando ci sono, hanno la loro card', async () => {
      const wrapper = await montaCard({ maiInvitati: { voci: [{ id: 'p1', nome: 'Luca', cognome: 'Verdi', email: 'luca@example.com' }], totale: 1 } })
      expect(titoli(wrapper)).toEqual(['Pazienti da invitare'])
      vi.mocked(pazientiApi.invita).mockResolvedValueOnce(undefined as never)
      await wrapper.get('[data-test="da-fare-invita"]').trigger('click')
      await flushPromises()
      expect(wrapper.emitted('invitato')).toEqual([['p1']])
    })

    it('da telefono le visite stanno in alto e il resto sotto', async () => {
      expect(titoli(await montaCard({ daConcludere: visite, bozze, parte: 'visite' }))).toEqual(['Visite da concludere'])
      expect(titoli(await montaCard({ daConcludere: visite, bozze, parte: 'resto' }))).toEqual(['Piani'])
      expect(titoli(await montaCard({ parte: 'visite' }))).toEqual([])
      expect(titoli(await montaCard({ parte: 'resto' }))).toEqual(['Da fare'])
    })

    it('propone il piano a chi è stato visitato, e «Vedi tutti» porta i filtri', async () => {
      const wrapper = await montaCard({
        senzaPiano: { voci: [{ id: 'p1', nome: 'Luca', cognome: 'Verdi', dataUltimaVisita: '2026-12-11' }], totale: 4 },
      })
      const scheda = wrapper.get('[data-test="da-fare-senza-piano"]')

      expect(scheda.text()).toContain('Luca Verdi')
      expect(scheda.text()).toContain("Visita dell'11 dic 2026")
      expect(scheda.get('[data-test="da-fare-nuovo-piano"]').attributes('href')).toBe('/piani-alimentari/nuovo?pazienteId=p1')
      expect(scheda.get('a[href^="/pazienti?"]').attributes('href')).toBe('/pazienti?piano=nessuno&ultimaVisitaDa=2026-10-29')
    })

    it('se non si è caricato niente offre Riprova', async () => {
      const wrapper = await montaCard({ daConcludere: fallito, senzaPiano: fallito, inScadenza: fallito, bozze: fallito, maiInvitati: fallito, tuttoFallito: true })
      expect(titoli(wrapper)).toEqual(['Da fare'])

      await wrapper.get('button').trigger('click')
      expect(wrapper.emitted('riprova')).toHaveLength(1)
    })

    describe('archiviati da più di un anno', () => {
      const archiviato = (id: string, nome: string) => ({ id, nome, cognome: 'Verdi', archiviatoIl: '2025-11-12' })
      async function montaArchiviati(voci: ReturnType<typeof archiviato>[] | null, altro = {}) {
        const router = creaRouter()
        await router.push('/')
        return mount(ArchiviatiCard, { props: { archiviati: { voci, totale: voci?.length ?? 0 }, ...altro }, attachTo: document.body, global: { plugins: [router] } })
      }

      it('la card c’è solo se c’è qualcuno', async () => {
        expect(titoli(await montaArchiviati([]))).toEqual([])
        const wrapper = await montaArchiviati([archiviato('p1', 'Luca')])
        expect(titoli(wrapper)).toEqual(['Archiviati da più di un anno'])
        expect(wrapper.text()).toContain('Luca Verdi')
        expect(wrapper.text()).toContain('Archiviato il 12 nov 2025')
        expect(wrapper.get('a').attributes('href')).toBe('/pazienti/p1')
      })

      it('«Tieni» lo conserva e lo segnala alla Dashboard; se fallisce resta', async () => {
        const wrapper = await montaArchiviati([archiviato('p1', 'Luca')])
        vi.mocked(pazientiApi.conserva).mockRejectedValueOnce(new Error('rete')).mockResolvedValueOnce(undefined)
        const tieni = wrapper.get('[data-test="da-fare-tieni"]')
        await tieni.trigger('click')
        await flushPromises()
        expect(wrapper.emitted('archiviatoRivisto')).toBeUndefined()
        await tieni.trigger('click')
        await flushPromises()
        expect(pazientiApi.conserva).toHaveBeenLastCalledWith('p1')
        expect(wrapper.emitted('archiviatoRivisto')).toEqual([['p1']])
      })

      async function montaDashboard(nomi: string[]) {
        vi.mocked(pazientiApi.archiviatiDaRivedere).mockResolvedValueOnce(nomi.map((n) => archiviato(n, n)))
        const router = creaRouter()
        await router.push('/')
        const wrapper = mount(DashboardView, { attachTo: document.body, global: { plugins: [router, createTestingPinia()] } })
        await flushPromises()
        const card = wrapper.getComponent(ArchiviatiCard)
        return { wrapper, card, nomi: () => card.props('archiviati').voci?.map((p: { id: string }) => p.id) }
      }

      it('«Elimina» apre la finestra di quel paziente, e una volta eliminato la riga sparisce', async () => {
        const { wrapper, card, nomi } = await montaDashboard(['p1', 'p2'])
        card.vm.$emit('elimina', archiviato('p2', 'Sara'))
        await flushPromises()
        // Fuori dal riquadro, che esiste in due copie: ruotando il telefono la finestra resta aperta.
        expect(card.findComponent(EliminaPazienteDialog).exists()).toBe(false)
        const dialogo = wrapper.getComponent(EliminaPazienteDialog)
        expect(dialogo.props()).toMatchObject({ open: true, paziente: { id: 'p2' } })
        dialogo.vm.$emit('eliminato')
        await flushPromises()
        expect(nomi()).toEqual(['p1'])
      })

      it('se nel frattempo è stato ripristinato, la riga sparisce chiudendo la finestra', async () => {
        const { wrapper, card, nomi } = await montaDashboard(['p1', 'p2'])
        card.vm.$emit('elimina', archiviato('p2', 'Sara'))
        await flushPromises()
        const dialogo = wrapper.getComponent(EliminaPazienteDialog)
        dialogo.vm.$emit('ripristinato')
        await flushPromises()
        expect(nomi()).toEqual(['p1', 'p2'])
        dialogo.vm.$emit('update:open', false)
        await flushPromises()
        expect(nomi()).toEqual(['p1'])
      })

      it('«Elimina» sulla riga chiede di eliminare quel paziente', async () => {
        const wrapper = await montaArchiviati([archiviato('p1', 'Luca'), archiviato('p2', 'Sara')])
        await wrapper.findAll('[data-test="da-fare-elimina"]')[1]!.trigger('click')
        expect(wrapper.emitted('elimina')).toMatchObject([[{ id: 'p2' }]])
      })

      it('«Tieni» su un paziente ripristinato altrove toglie la riga senza dire che resta archiviato', async () => {
        const riuscito = vi.spyOn(toast, 'success')
        const wrapper = await montaArchiviati([archiviato('p1', 'Luca')])
        vi.mocked(pazientiApi.conserva).mockRejectedValueOnce(new ApiError(409, ''))
        await wrapper.get('[data-test="da-fare-tieni"]').trigger('click')
        await flushPromises()
        expect(wrapper.emitted('archiviatoRivisto')).toEqual([['p1']])
        expect(riuscito).not.toHaveBeenCalled()
        riuscito.mockRestore()
      })

      it('tolta una riga il fuoco passa a quella che ne prende il posto, ma non si porta via a chi è altrove', async () => {
        const voci = ['a', 'b', 'c'].map((id) => archiviato(id, id))
        const wrapper = await montaArchiviati(voci)
        vi.mocked(pazientiApi.conserva).mockResolvedValue(undefined)
        const tieni = (i: number) => wrapper.findAll<HTMLButtonElement>('[data-test="da-fare-tieni"]')[i]!
        tieni(1).element.focus()
        await tieni(1).trigger('click')
        await flushPromises()
        await wrapper.setProps({ archiviati: { voci: [voci[0], voci[2]], totale: 2 } } as never)
        await flushPromises()
        expect(document.activeElement?.getAttribute('aria-label')).toBe('Tieni c Verdi')

        // Chi intanto si è spostato altrove resta dov'è.
        await tieni(1).trigger('click')
        tieni(0).element.focus()
        await wrapper.setProps({ archiviati: { voci: [voci[0]!], totale: 1 } })
        await flushPromises()
        expect(document.activeElement?.getAttribute('aria-label')).toBe('Tieni a Verdi')
      })

      it('rivisto l’ultimo la card sparisce e il fuoco passa al titolo di «Pazienti da richiamare»', async () => {
        vi.mocked(pazientiApi.conserva).mockResolvedValue(undefined)
        const { wrapper } = await montaDashboard(['p1'])
        const tieni = wrapper.get<HTMLButtonElement>('[data-test="da-fare-tieni"]')
        tieni.element.focus()
        await tieni.trigger('click')
        await flushPromises()
        expect(wrapper.text()).not.toContain('Archiviati da più di un anno')
        expect(document.activeElement?.textContent).toBe('Pazienti da richiamare')
      })

      it('dopo «Tieni» si può annullare, e se non riesce si può riprovare', async () => {
        const riuscito = vi.spyOn(toast, 'success')
        const fallito = vi.spyOn(toast, 'error')
        const luca = archiviato('p1', 'Luca')
        const wrapper = await montaArchiviati([luca])
        vi.mocked(pazientiApi.conserva).mockResolvedValueOnce(undefined)
        vi.mocked(pazientiApi.annullaConserva).mockRejectedValueOnce(new Error('rete')).mockResolvedValueOnce(undefined)
        await wrapper.get('[data-test="da-fare-tieni"]').trigger('click')
        await flushPromises()
        const azione = (spia: typeof riuscito | typeof fallito) => (spia.mock.lastCall![1] as { action: { label: string; onClick: () => void } }).action
        expect(azione(riuscito).label).toBe('Annulla')
        azione(riuscito).onClick()
        await flushPromises()
        expect(wrapper.emitted('archiviatoRiproposto')).toBeUndefined()
        expect(azione(fallito).label).toBe('Riprova')
        azione(fallito).onClick()
        await flushPromises()
        expect(pazientiApi.annullaConserva).toHaveBeenLastCalledWith('p1')
        expect(wrapper.emitted('archiviatoRiproposto')).toEqual([[luca]])
        riuscito.mockRestore()
        fallito.mockRestore()
      })

      it('annullando la riga torna al suo posto', async () => {
        const { card, nomi } = await montaDashboard(['p1', 'p2'])
        card.vm.$emit('archiviatoRivisto', 'p1')
        await flushPromises()
        card.vm.$emit('archiviatoRiproposto', { ...archiviato('p1', 'p1'), archiviatoIl: '2025-01-10' })
        await flushPromises()
        expect(nomi()).toEqual(['p1', 'p2'])
      })

      it('se non si caricano lo dice, con Riprova', async () => {
        const wrapper = await montaArchiviati(null)
        expect(wrapper.text()).toContain('Non è stato possibile caricare i pazienti archiviati da più di un anno.')
        await wrapper.get('[data-test="da-fare-riprova"]').trigger('click')
        expect(wrapper.emitted('riprova')).toHaveLength(1)
        // Fallito tutto, lo dice già la card «Da fare».
        expect(titoli(await montaArchiviati(null, { senzaErrore: true }))).toEqual([])
      })

      it('con molti ne mostra tre, poi tutti', async () => {
        const wrapper = await montaArchiviati(['a', 'b', 'c', 'd'].map((id) => archiviato(id, id)))
        expect(wrapper.findAll('[data-test="da-fare-tieni"]')).toHaveLength(3)
        await wrapper.get('[data-test="da-fare-archiviati-tutti"]').trigger('click')
        expect(wrapper.findAll('[data-test="da-fare-tieni"]')).toHaveLength(4)
      })

      it('la Dashboard li carica e toglie la riga dopo la scelta', async () => {
        vi.mocked(pazientiApi.archiviatiDaRivedere).mockResolvedValueOnce([archiviato('p1', 'Zeno')])
        const router = creaRouter()
        await router.push('/')
        const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
        await flushPromises()
        const card = wrapper.getComponent(ArchiviatiCard)
        expect(card.props('archiviati')).toMatchObject({ totale: 1, voci: [{ nome: 'Zeno' }] })
        card.vm.$emit('archiviatoRivisto', 'p1')
        await flushPromises()
        expect(card.props('archiviati')).toEqual({ totale: 0, voci: [] })
        wrapper.unmount()
      })
    })

    it('le card sono in ordine di urgenza a ogni larghezza', async () => {
      const originale = window.matchMedia
      const ieri = aggiungiGiorni(oggiIso(), -1)
      const ordine = async (larghezza: number) => {
        window.matchMedia = ((query: string) => {
          const min = /min-width: ([\d.]+)/.exec(query), max = /max-width: ([\d.]+)/.exec(query)
          return { matches: (!min || larghezza >= +min[1]!) && (!max || larghezza <= +max[1]!), media: query, addEventListener() {}, removeEventListener() {} }
        }) as never
        vi.mocked(pazientiApi.conteggioAttivi).mockResolvedValue(3)
        vi.mocked(pazientiApi.cerca).mockResolvedValue({ contenuto: [], totaleElementi: 0 } as never)
        vi.mocked(pianiApi.cerca).mockResolvedValue({ contenuto: [{ id: 'b1', nome: 'Bozza', pazienteNomeCompleto: 'Sara Conti', dataFine: null }], totaleElementi: 1 } as never)
        vi.mocked(agendaApi.elenco).mockResolvedValue([{ ...visita('p1'), stato: 'PROGRAMMATA', data: ieri, durataMinuti: 60, dataFine: null }] as never)
        vi.mocked(pazientiApi.archiviatiDaRivedere).mockResolvedValue([{ id: 'p9', nome: 'Zeno', cognome: 'Verdi', archiviatoIl: '2025-11-12' }])
        const router = creaRouter()
        await router.push('/')
        const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
        await flushPromises()
        const nomi = titoli(wrapper).filter((t) => /Prossimi|concludere|Piani|richiamare|Archiviati/.test(t))
        wrapper.unmount()
        return nomi
      }
      try {
        expect(await ordine(1440)).toEqual(['Prossimi impegni', 'Pazienti da richiamare', 'Archiviati da più di un anno', 'Visite da concludere', 'Piani'])
        expect(await ordine(1000)).toEqual(['Prossimi impegni', 'Visite da concludere', 'Piani', 'Pazienti da richiamare', 'Archiviati da più di un anno'])
        expect(await ordine(375)).toEqual(['Visite da concludere', 'Prossimi impegni', 'Piani', 'Pazienti da richiamare', 'Archiviati da più di un anno'])
      } finally {
        window.matchMedia = originale
      }
    })

    it('la Dashboard cerca chi è stato visitato negli ultimi 60 giorni e non ha un piano', async () => {
      vi.mocked(pazientiApi.cerca).mockClear()
      const router = creaRouter()
      await router.push('/')
      mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
      await flushPromises()

      expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({
        senzaPiano: true, dataUltimaVisitaDa: aggiungiGiorni(oggiIso(), -60), archiviato: false,
      }))
    })
  })

  it('mostra il numero di pazienti attivi restituito dal server', async () => {
    vi.mocked(pazientiApi.conteggioAttivi).mockResolvedValue(2)
    const router = creaRouter()
    router.push('/')
    await router.isReady()
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    await flushPromises()

    expect(wrapper.text()).toContain('2')
    expect(wrapper.text()).not.toContain('Disponibile a breve')
  })

  it('mostra un trattino se il caricamento fallisce', async () => {
    vi.mocked(pazientiApi.conteggioAttivi).mockRejectedValue(new Error('rete'))
    const router = creaRouter()
    router.push('/')
    await router.isReady()
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    await flushPromises()

    expect(wrapper.text()).toContain('—')
  })

  it('aggiorna la frase del giorno con il passare dell\'ora, senza ricaricare', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date(2026, 11, 21, 8, 0))
    vi.mocked(agendaApi.elenco).mockClear().mockResolvedValue([{
      id: 'v1', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-21', oraInizio: '09:00', durataMinuti: 60,
      pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: null, linkVideo: null,
      fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
      dataFine: null, oraFine: null, giornataIntera: false,
    }])
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    try {
      await flushPromises()
      expect(wrapper.get('[data-test="dashboard-riepilogo"]').text()).toBe('Oggi hai 1 visita.')
      const impegni = wrapper.get('[data-test="dashboard-prossime-visite"]')
      expect(impegni.text()).toContain('09:00')

      await vi.advanceTimersByTimeAsync(121 * 60_000)
      expect(wrapper.get('[data-test="dashboard-riepilogo"]').text()).toBe('Per oggi le visite sono finite, ma 1 è da concludere.')
      expect(impegni.text()).not.toContain('09:00')
      expect(agendaApi.elenco).toHaveBeenCalledTimes(1)
    } finally {
      wrapper.unmount()
      vi.useRealTimers()
    }
  })

  it('al cambio di giorno ricarica con le date nuove, tenendo a video i dati già caricati', async () => {
    vi.useFakeTimers()
    // Domenica sera: a mezzanotte cambiano giorno e settimana.
    vi.setSystemTime(new Date(2026, 11, 27, 23, 59))
    vi.mocked(agendaApi.elenco).mockReset().mockResolvedValue([{
      id: 'ieri', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-27', oraInizio: '09:00', durataMinuti: 60,
      pazienteId: null, pazienteNome: 'Lucia', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
      fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
      dataFine: null, oraFine: null, giornataIntera: false,
    }])
    vi.mocked(pazientiApi.conteggioAttivi).mockReset().mockResolvedValue(2)
    vi.mocked(pianiApi.cerca).mockClear()
    let richiami = 0
    vi.mocked(pazientiApi.cerca).mockReset().mockImplementation(async (filtri) => {
      if (!filtri?.senzaProssimaVisita) return { contenuto: [], totaleElementi: 0 } as never
      // La ricarica non risponde: si deve continuare a vedere l'elenco di prima.
      if (richiami++ > 0) return new Promise<never>(() => {})
      return { contenuto: [{ id: 'p1', nome: 'Marta', cognome: 'Neri', dataUltimaVisita: null }], totaleElementi: 1 } as never
    })
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    try {
      await flushPromises()
      expect(wrapper.text()).toContain('Domenica 27 dicembre 2026')
      expect(wrapper.text()).toContain('Marta Neri')

      await vi.advanceTimersByTimeAsync(60_000)

      expect(wrapper.text()).toContain('Lunedì 28 dicembre 2026')
      expect(agendaApi.elenco).toHaveBeenCalledTimes(2)
      expect(agendaApi.elenco).toHaveBeenLastCalledWith('2026-11-28', '2027-01-03')
      expect(pazientiApi.conteggioAttivi).toHaveBeenCalledTimes(2)
      expect(pianiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ stato: 'ATTIVO', dataFineDa: '2026-12-28', dataFineA: '2027-01-03' }))
      expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ senzaProssimaVisita: true, dataUltimaVisitaA: '2026-11-16' }))
      expect(wrapper.get('[data-test="dashboard-prossime-visite"]').text()).not.toContain('Lucia Ferri')
      expect(wrapper.get('[data-test="dashboard-riepilogo"]').text()).toBe('Oggi non hai impegni in programma.')
      expect(wrapper.text()).toContain('Marta Neri')
    } finally {
      vi.useRealTimers()
    }
  })

  it('il passare dei minuti nello stesso giorno non ricarica nulla', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date(2026, 11, 21, 10, 0))
    vi.mocked(agendaApi.elenco).mockReset().mockResolvedValue([])
    vi.mocked(pazientiApi.conteggioAttivi).mockReset().mockResolvedValue(2)
    vi.mocked(pazientiApi.cerca).mockReset().mockResolvedValue({ contenuto: [], totaleElementi: 0 } as never)
    vi.mocked(pianiApi.cerca).mockClear()
    const router = creaRouter()
    await router.push('/')
    mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    try {
      await flushPromises()
      const chiamate = () => [agendaApi.elenco, pazientiApi.conteggioAttivi, pazientiApi.cerca, pianiApi.cerca]
        .map((f) => vi.mocked(f).mock.calls.length)
      const iniziali = chiamate()
      await vi.advanceTimersByTimeAsync(5 * 60_000)
      expect(chiamate()).toEqual(iniziali)
    } finally {
      vi.useRealTimers()
    }
  })

  it('la visita che subentra nei «Prossimi impegni» ha il suo contesto, senza richieste ripetute', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date(2026, 11, 21, 8, 0))
    vi.mocked(agendaApi.elenco).mockReset().mockResolvedValue([1, 2, 3, 4, 5, 6, 7].map((n) => ({
      id: `v${n}`, tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-21', oraInizio: `${String(8 + n).padStart(2, '0')}:00`,
      durataMinuti: 60, pazienteId: `p${n}`, pazienteNome: 'Paziente', pazienteCognome: `${n}`, testo: null, linkVideo: null,
      fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
      dataFine: null, oraFine: null, giornataIntera: false,
    })))
    vi.mocked(pazientiApi.dettaglio).mockReset().mockResolvedValue({ pianoStato: 'BOZZA' } as never)
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    try {
      await flushPromises()
      const piani = () => wrapper.findAll('[data-test="dashboard-visita-piano"]')
      expect(piani()).toHaveLength(6)
      expect(pazientiApi.dettaglio).toHaveBeenCalledTimes(6)

      // Alle 10:01 la prima visita è finita e subentra la settima.
      // Si salta con l'orologio e si fa scattare un solo minuto: avanzare ora per ora rallenta il test.
      vi.setSystemTime(new Date(2026, 11, 21, 10, 0))
      await vi.advanceTimersByTimeAsync(60_000)
      expect(pazientiApi.dettaglio).toHaveBeenCalledTimes(7)
      expect(pazientiApi.dettaglio).toHaveBeenLastCalledWith('p7')
      expect(piani()).toHaveLength(6)

      // A mezzanotte si rileggono tutti quelli ancora in lista.
      vi.mocked(agendaApi.elenco).mockResolvedValue([{
        id: 'domani', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-22', oraInizio: '09:00', durataMinuti: 60,
        pazienteId: 'p7', pazienteNome: 'Paziente', pazienteCognome: '7', testo: null, linkVideo: null,
        fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
        dataFine: null, oraFine: null, giornataIntera: false,
      }])
      vi.mocked(pazientiApi.dettaglio).mockClear()
      vi.setSystemTime(new Date(2026, 11, 21, 23, 59))
      await vi.advanceTimersByTimeAsync(60_000)
      expect(pazientiApi.dettaglio).toHaveBeenLastCalledWith('p7')
      expect(pazientiApi.dettaglio).toHaveBeenCalledTimes(1)
      expect(piani()).toHaveLength(1)
    } finally {
      vi.useRealTimers()
    }
  })

  it('ignora le risposte partite prima del cambio di giorno e arrivate dopo', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date(2026, 11, 27, 23, 59))
    const inRitardo: Array<() => void> = []
    /** La prima richiesta resta appesa e fallisce a comando; le successive rispondono subito. */
    function lentaPoi<T>(risposta: T) {
      let prima = true
      return () => {
        if (!prima) return Promise.resolve(risposta)
        prima = false
        return new Promise<T>((_, rifiuta) => inRitardo.push(() => rifiuta(new Error('rete'))))
      }
    }
    const agenda = lentaPoi([{
      id: 'nuova', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-28', oraInizio: '09:00', durataMinuti: 60,
      pazienteId: null, pazienteNome: 'Lucia', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
      fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
      dataFine: null, oraFine: null, giornataIntera: false,
    }] as never)
    const richiami = lentaPoi({ contenuto: [{ id: 'p1', nome: 'Marta', cognome: 'Neri', dataUltimaVisita: null }], totaleElementi: 1 })
    const scadenze = lentaPoi({ contenuto: [], totaleElementi: 0 })
    vi.mocked(agendaApi.elenco).mockReset().mockImplementation(agenda)
    vi.mocked(pazientiApi.conteggioAttivi).mockReset().mockImplementation(lentaPoi(7))
    vi.mocked(pazientiApi.cerca).mockReset().mockImplementation((filtri) =>
      (filtri?.senzaProssimaVisita ? richiami() : Promise.resolve({ contenuto: [], totaleElementi: 0 })) as never)
    vi.mocked(pianiApi.cerca).mockReset().mockImplementation((filtri) =>
      (filtri?.stato === 'ATTIVO' ? scadenze() : Promise.resolve({ contenuto: [], totaleElementi: 0 })) as never)
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    try {
      await flushPromises()
      await vi.advanceTimersByTimeAsync(60_000)
      expect(inRitardo).toHaveLength(4)
      inRitardo.forEach((fallisci) => fallisci())
      await flushPromises()

      expect(wrapper.get('[data-test="dashboard-prossime-visite"]').text()).toContain('Lucia Ferri')
      expect(wrapper.text()).toContain('Marta Neri')
      expect(wrapper.text()).toContain('Niente in sospeso')
      expect(wrapper.text()).not.toContain('non disponibile')
      expect(wrapper.text()).not.toContain('Non è stato possibile')
    } finally {
      vi.useRealTimers()
    }
  })

  it('mostra i giorni liberi solo dopo il caricamento dei sette giorni di Agenda', async () => {
    vi.mocked(agendaApi.elenco).mockRejectedValueOnce(new Error('rete')).mockResolvedValueOnce([])
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
    await flushPromises()

    const striscia = wrapper.get('[data-test="dashboard-settimana"]')
    const lunedi = inizioSettimana(oggiIso())
    expect(agendaApi.elenco).toHaveBeenCalledWith(aggiungiGiorni(oggiIso(), -30), aggiungiGiorni(lunedi, 6))
    expect(striscia.findAll('a')).toHaveLength(7)
    expect(striscia.text()).toContain('Riepilogo agenda non disponibile')
    expect(striscia.text()).not.toContain('Libero')

    await wrapper.get('button[aria-label="Riprova a caricare gli impegni"]').trigger('click')
    await flushPromises()
    expect(striscia.text()).toContain('Libero')
    expect(striscia.text()).not.toContain('non disponibile')
    wrapper.unmount()
  })

  describe('senza pazienti', () => {
    async function monta({ attivi = 0, archiviati = 0 as number | Error, agenda = [] as unknown[] } = {}) {
      vi.mocked(pazientiApi.conteggioAttivi).mockReset().mockResolvedValue(attivi)
      vi.mocked(pazientiApi.cerca).mockReset().mockImplementation(async (filtri) => {
        if (filtri?.archiviato && archiviati instanceof Error) throw archiviati
        return { contenuto: [], totaleElementi: filtri?.archiviato ? archiviati : 0 } as never
      })
      vi.mocked(pianiApi.cerca).mockReset().mockResolvedValue({ contenuto: [], totaleElementi: 0 } as never)
      vi.mocked(agendaApi.elenco).mockReset().mockResolvedValue(agenda as never)
      const router = creaRouter()
      router.addRoute({ path: '/pazienti/nuovo', component: { template: '<div/>' } })
      await router.push('/')
      const wrapper = mount(DashboardView, { global: { plugins: [router, createTestingPinia()] } })
      await flushPromises()
      return wrapper
    }
    const PRIMO = '[data-test="dashboard-primo-paziente"]'
    const IMPEGNI = '[data-test="dashboard-prossime-visite"]'
    const promemoria = {
      id: 'p', tipo: 'PROMEMORIA', stato: null, data: oggiIso(), oraInizio: null, durataMinuti: null,
      pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: 'Chiamare il laboratorio', linkVideo: null,
      fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45, dataFine: null, oraFine: null, giornataIntera: false,
    }

    it('invita a creare il primo e toglie i riquadri senza dati', async () => {
      const wrapper = await monta()
      expect(wrapper.findAll(PRIMO)).toHaveLength(1)
      expect(wrapper.get(`${PRIMO} a`).attributes('href')).toBe('/pazienti/nuovo')
      expect(wrapper.find(IMPEGNI).exists()).toBe(false)
      expect(wrapper.findComponent(DaFareCard).exists()).toBe(false)
    })

    it('gli impegni già in agenda restano visibili sotto l\'invito', async () => {
      const wrapper = await monta({ agenda: [promemoria] })
      expect(wrapper.find(PRIMO).exists()).toBe(true)
      expect(wrapper.get(IMPEGNI).text()).toContain('Chiamare il laboratorio')
    })

    it.each<[string, Parameters<typeof monta>[0]]>([
      ['c\'è almeno un paziente', { attivi: 1 }],
      ['i pazienti sono tutti archiviati', { archiviati: 2 }],
      ['non si riesce a sapere se ce ne sono di archiviati', { archiviati: new Error('rete') }],
    ])('la Dashboard resta quella normale se %s', async (_caso, dati) => {
      const wrapper = await monta(dati)
      expect(wrapper.find(PRIMO).exists()).toBe(false)
      expect(wrapper.find(IMPEGNI).exists()).toBe(true)
      expect(wrapper.findComponent(DaFareCard).exists()).toBe(true)
    })

    // Rifinitura 6: «altro» si dice solo se in settimana c'è già stato qualcosa.
    it('con la settimana vuota dice «Nessun impegno», con un impegno già passato «Nessun altro impegno»', async () => {
      expect((await monta({ attivi: 1 })).get(IMPEGNI).text()).toContain('Nessun impegno questa settimana')
      const fatto = { ...promemoria, fatto: true }
      expect((await monta({ attivi: 1, agenda: [fatto] })).get(IMPEGNI).text()).toContain('Nessun altro impegno questa settimana')
    })
  })
})
