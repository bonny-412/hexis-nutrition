import { afterEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import DashboardView from './DashboardView.vue'
import DaFareCard from '@/components/dashboard/DaFareCard.vue'
import * as pazientiApi from '@/api/pazienti'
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
  it('mostra conteggi e un solo pannello Da fare e consente di cambiare tab da tastiera', async () => {
    const router = creaRouter()
    await router.push('/')
    const wrapper = mount(DaFareCard, {
      props: {
        oggi: '2026-11-25',
        fineFinestraScadenze: '2026-12-02',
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
    const [, , scadenze, bozze, inviti] = wrapper.findAll('[role="tab"]')
    expect(bozze?.text()).toContain('2')
    expect(bozze?.attributes('aria-selected')).toBe('true')
    expect(wrapper.text()).toContain('Piano di prova')
    expect(wrapper.get('a[href="/piani-alimentari?stato=BOZZA"]').text()).toContain('Vedi tutti')

    await inviti?.trigger('keydown', { key: 'Enter' })
    expect(inviti?.attributes('aria-selected')).toBe('true')
    expect(scadenze?.attributes('aria-selected')).toBe('false')
    expect(wrapper.text()).toContain('Tutti i pazienti sono stati invitati.')
    expect(wrapper.text()).not.toContain('Piano di prova')
    wrapper.unmount()
  })

  describe('Da fare: senza piano e Riprova', () => {
    const vuoto = { voci: [], totale: 0 }
    const props = {
      oggi: '2026-12-28', fineFinestraScadenze: '2027-01-04', senzaPianoDa: '2026-10-29',
      daConcludere: vuoto, senzaPiano: vuoto, inScadenza: vuoto, bozze: vuoto, maiInvitati: vuoto,
    }
    async function montaCard(parziale: object) {
      const router = creaRouter()
      await router.push('/')
      return mount(DaFareCard, { props: { ...props, ...parziale } as never, global: { plugins: [router] } })
    }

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
      const fallito = { voci: null, totale: 0 }
      const wrapper = await montaCard({ daConcludere: fallito, senzaPiano: fallito, inScadenza: fallito, bozze: fallito, maiInvitati: fallito })

      await wrapper.get('button').trigger('click')
      expect(wrapper.emitted('riprova')).toHaveLength(1)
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
