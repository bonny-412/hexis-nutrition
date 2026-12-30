import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import { toast } from 'vue-sonner'
import PazientiListView from './PazientiListView.vue'
import PazienteRigaAzioni from '@/components/pazienti/PazienteRigaAzioni.vue'
import { DatePicker } from '@/components/ui/date-picker'
import * as pazientiApi from '@/api/pazienti'
import type { PaginaPazienti, Paziente } from '@/api/pazienti'

// Questi test coprono anche inviti e stato account: si provano con l'area paziente accesa (decisione 0012).
vi.mock('@/config/funzioni', () => ({ AREA_PAZIENTE_ATTIVA: true }))
vi.mock('@/api/pazienti')
vi.mock('vue-sonner', () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

function creaRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: { template: '<div/>' } },
      { path: '/agenda', name: 'agenda', component: { template: '<div/>' } },
      { path: '/pazienti', name: 'pazienti', component: PazientiListView },
      { path: '/pazienti/nuovo', name: 'paziente-nuovo', component: { template: '<div/>' } },
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
}

const pazienteEsempio = {
  id: '1', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
  telefono: '3331234567', dataNascita: '1990-01-01', sesso: 'M', lavoro: 'Impiegato', cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: 'ATTIVO' as const, note: null,
  statoAccount: 'MAI_INVITATO' as const, archiviato: false,
  obiettivoUltimaVisita: null as Paziente['obiettivoUltimaVisita'],
  dataUltimaVisita: null as Paziente['dataUltimaVisita'],
  pianoNome: null as Paziente['pianoNome'],
  pianoStato: null as Paziente['pianoStato'],
  pianoDataFine: null as Paziente['pianoDataFine'],
  dataInizioObiettivo: null as Paziente['dataInizioObiettivo'],
  prossimaVisita: null as Paziente['prossimaVisita'],
}

function paginaCon(contenuto: typeof pazienteEsempio[]): PaginaPazienti {
  return { contenuto, paginaCorrente: 0, dimensionePagina: 20, totaleElementi: contenuto.length, totalePagine: 1 }
}

async function montaView(attachToBody = false, percorso = '/pazienti') {
  const router = creaRouter()
  router.push(percorso)
  await router.isReady()
  const wrapper = mount(PazientiListView, {
    attachTo: attachToBody ? document.body : undefined,
    global: { plugins: [router, createTestingPinia()] },
  })
  await flushPromises()
  return wrapper
}

afterEach(() => {
  vi.useRealTimers()
  vi.mocked(toast.error).mockClear()
  vi.mocked(toast.success).mockClear()
})

describe('PazientiListView', () => {
  it('applica il filtro Mai invitato dalla Dashboard già alla prima richiesta', async () => {
    vi.mocked(pazientiApi.cerca).mockClear()
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView(false, '/pazienti?statoAccount=MAI_INVITATO')
    expect(pazientiApi.cerca).toHaveBeenCalledTimes(1)
    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ statoAccount: 'MAI_INVITATO', archiviato: false }))
    expect(wrapper.get('button[aria-pressed="true"]').text()).toBe('Mai invitato')
    wrapper.unmount()
  })

  it('da «Senza piano» della Dashboard arriva già filtrata, con i filtri in vista, e pulisce l\'indirizzo', async () => {
    vi.mocked(pazientiApi.cerca).mockClear()
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView(false, '/pazienti?piano=nessuno&ultimaVisitaDa=2026-10-29')

    expect(pazientiApi.cerca).toHaveBeenCalledTimes(1)
    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({
      senzaPiano: true, dataUltimaVisitaDa: '2026-10-29', ordinaPer: 'dataUltimaVisita', direzione: 'desc',
    }))
    expect(wrapper.get('#filtro-piano').text()).toBe('Senza attivo o bozza')
    expect(wrapper.vm.$route.query).toEqual({})
    wrapper.unmount()
  })

  it('ignora una data non valida nell\'indirizzo', async () => {
    vi.mocked(pazientiApi.cerca).mockClear()
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView(false, '/pazienti?piano=nessuno&ultimaVisitaDa=ieri')

    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ senzaPiano: true, dataUltimaVisitaDa: undefined }))
    wrapper.unmount()
  })

  it('mostra i pazienti caricati dal backend con le colonne reali', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()

    expect(wrapper.text()).toContain('Luca Verdi')
    expect(wrapper.text()).toContain('luca@example.com')
    expect(wrapper.text()).toContain('Obiettivo')
    expect(wrapper.text()).toContain('Invita')
  })

  it('mostra l\'obiettivo dell\'ultima visita con la data quando presente, "—" quando assente', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([
      { ...pazienteEsempio, id: '1', obiettivoUltimaVisita: 'IPERTROFIA', dataUltimaVisita: '2026-01-12' },
      { ...pazienteEsempio, id: '2', email: 'senza-visite@example.com' },
    ]))
    const wrapper = await montaView()

    expect(wrapper.text()).toContain('Ipertrofia')
    expect(wrapper.text()).toContain('12 gen 2026')

    const righe = wrapper.findAll('tbody tr')
    expect(righe[1].text()).toContain('—')
  })

  it('chiama cerca() invece di lista() e non richiede lista completa', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    await montaView()

    expect(pazientiApi.cerca).toHaveBeenCalled()
    expect(pazientiApi.lista).not.toHaveBeenCalled()
  })

  it('la ricerca testuale è debounced e richiama cerca() con il testo digitato', async () => {
    vi.useFakeTimers()
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()
    vi.mocked(pazientiApi.cerca).mockClear()

    await wrapper.find('input[type="search"]').setValue('marco')
    expect(pazientiApi.cerca).not.toHaveBeenCalled()

    vi.advanceTimersByTime(300)
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ ricerca: 'marco', pagina: 0 }))
  })

  it('il click su un chip di stato richiama cerca() con statoAccount filtrato', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()
    vi.mocked(pazientiApi.cerca).mockClear()

    const chipAttivo = wrapper.findAll('button').find((b) => b.text() === 'Attivo')
    await chipAttivo?.trigger('click')
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ statoAccount: 'ATTIVO', pagina: 0 }))
  })

  it('i filtri avanzati (obiettivo, intervallo date ultima visita) richiamano cerca() con i parametri', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()

    await wrapper.get('[data-test="filtri-avanzati-toggle"]').trigger('click')
    await flushPromises()
    vi.mocked(pazientiApi.cerca).mockClear()

    const pickerDataDa = wrapper.findAllComponents(DatePicker).find((c) => c.props('id') === 'data-ultima-visita-da')
    await pickerDataDa?.vm.$emit('update:modelValue', '1990-01-01')
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ dataUltimaVisitaDa: '1990-01-01', pagina: 0 }))
  })

  it('il toggle "Mostra pazienti archiviati" richiama cerca() con archiviato:true e nasconde Invita', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()
    await wrapper.get('[data-test="filtri-avanzati-toggle"]').trigger('click')
    await flushPromises()

    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce(paginaCon([{ ...pazienteEsempio, archiviato: true }]))
    await wrapper.find('#filtro-mostra-archiviati').trigger('click')
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ archiviato: true, pagina: 0 }))
    expect(wrapper.findAll('button').some((b) => b.text() === 'Invita')).toBe(false)
  })

  it('"Pulisci filtri" resetta ricerca/filtri e richiama cerca() senza criteri attivi', async () => {
    vi.useFakeTimers()
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()
    await wrapper.find('input[type="search"]').setValue('marco')
    await wrapper.get('[data-test="filtri-avanzati-toggle"]').trigger('click')
    await flushPromises()

    const pulisci = wrapper.findAll('button').find((b) => b.text() === 'Pulisci filtri')
    await pulisci?.trigger('click')
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({
      ricerca: undefined, statoAccount: undefined, obiettivo: undefined,
      dataUltimaVisitaDa: undefined, dataUltimaVisitaA: undefined, archiviato: false, pagina: 0,
    }))
  })

  it('il click su un header ordinabile cicla asc → desc → nessun ordinamento su tre click', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()
    vi.mocked(pazientiApi.cerca).mockClear()

    const headerPaziente = wrapper.findAll('th button').find((b) => b.text().includes('Paziente'))
    await headerPaziente?.trigger('click')
    await flushPromises()
    expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ ordinaPer: 'cognome', direzione: 'asc' }))

    await headerPaziente?.trigger('click')
    await flushPromises()
    expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ ordinaPer: 'cognome', direzione: 'desc' }))

    await headerPaziente?.trigger('click')
    await flushPromises()
    expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ ordinaPer: undefined, direzione: undefined }))
  })

  it('mostra lo stato vuoto "primo paziente" se non ci sono pazienti e nessun filtro attivo', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([]))
    const wrapper = await montaView()

    expect(wrapper.text()).toContain('Nessun paziente presente')
  })

  it('mostra lo stato vuoto "per filtro" se la ricerca non trova risultati', async () => {
    vi.useFakeTimers()
    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()

    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce(paginaCon([]))
    await wrapper.find('input[type="search"]').setValue('nessuna-corrispondenza-xyz')
    vi.advanceTimersByTime(300)
    await flushPromises()

    expect(wrapper.text()).toContain('Nessun paziente per «nessuna-corrispondenza-xyz»')
  })

  it('mostra un errore con bottone Riprova se il caricamento fallisce, e Riprova richiama cerca()', async () => {
    vi.mocked(pazientiApi.cerca).mockRejectedValue(new Error('500'))
    const wrapper = await montaView()

    expect(wrapper.text()).toContain('Non è stato possibile caricare i pazienti.')

    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce(paginaCon([pazienteEsempio]))
    const riprova = wrapper.findAll('button').find((b) => b.text() === 'Riprova')
    await riprova?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('Luca Verdi')
  })

  it.each([
    ['in tabella', 'table'],
    ['nelle schede', '[data-test="schede-pazienti"]'],
  ])('invita dalla pillola e ne aggiorna lo stato %s', async (_, selettore) => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([{ ...pazienteEsempio }]))
    vi.mocked(pazientiApi.invita).mockResolvedValue(undefined)
    const wrapper = await montaView()

    const lista = wrapper.get(selettore)
    const pillola = lista.get('[data-test="badge-stato-account"]')
    expect(pillola.text()).toContain('Mai invitato')
    expect(lista.findAll('[data-test="pulsante-invita"]')).toHaveLength(1)
    await pillola.get('[data-test="pulsante-invita"]').trigger('click')
    await flushPromises()

    expect(pazientiApi.invita).toHaveBeenCalledWith('1')
    expect(pillola.text()).toContain('Invitato')
    expect(pillola.get('[data-test="pulsante-invita"]').text()).toBe('Reinvia invito')
    expect(toast.success).toHaveBeenCalledWith('Invito inviato.')
  })

  it('mostra un errore se l\'invito fallisce e non aggiorna lo stato del paziente', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([{ ...pazienteEsempio, statoAccount: 'MAI_INVITATO' }]))
    vi.mocked(pazientiApi.invita).mockRejectedValue(new Error('409'))
    const wrapper = await montaView()

    const pulsanteInvita = wrapper.findAll('button').find((b) => b.text() === 'Invita')
    await pulsanteInvita?.trigger('click')
    await flushPromises()

    expect(toast.error).toHaveBeenCalledWith('Non è stato possibile inviare l\'invito.')
    expect(wrapper.findAll('button').some((b) => b.text() === 'Invita')).toBe(true)
    expect(wrapper.text()).not.toContain('Reinvia invito')
  })

  it('archivia un paziente dal menu riga e ricarica la lista', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    vi.mocked(pazientiApi.archivia).mockResolvedValue(undefined)
    const wrapper = await montaView(true)

    await wrapper.find('[aria-label="Altre opzioni"]').trigger('click')
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="menu-archivia"]')?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(pazientiApi.archivia).toHaveBeenCalledWith('1')
    expect(pazientiApi.cerca).toHaveBeenCalledTimes(2)
    expect(toast.success).toHaveBeenCalledWith('Paziente archiviato.')
    wrapper.unmount()
  })

  it('mostra un errore se l\'archiviazione fallisce', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    vi.mocked(pazientiApi.archivia).mockRejectedValue(new Error('500'))
    const wrapper = await montaView(true)

    await wrapper.find('[aria-label="Altre opzioni"]').trigger('click')
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="menu-archivia"]')?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(pazientiApi.archivia).toHaveBeenCalledWith('1')
    expect(toast.error).toHaveBeenCalledWith('Non è stato possibile completare l\'operazione.')
    wrapper.unmount()
  })

  it('de-archivia un paziente dal menu riga in vista archiviati e ricarica la lista', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([{ ...pazienteEsempio, archiviato: true }]))
    vi.mocked(pazientiApi.deArchivia).mockResolvedValue(undefined)
    const wrapper = await montaView(true)
    await wrapper.get('[data-test="filtri-avanzati-toggle"]').trigger('click')
    await flushPromises()
    await wrapper.find('#filtro-mostra-archiviati').trigger('click')
    await flushPromises()

    await wrapper.find('[aria-label="Altre opzioni"]').trigger('click')
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="menu-de-archivia"]')?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(pazientiApi.deArchivia).toHaveBeenCalledWith('1')
    expect(toast.success).toHaveBeenCalledWith('Paziente ripristinato.')
    wrapper.unmount()
  })

  it('mostra un errore se la de-archiviazione fallisce', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([{ ...pazienteEsempio, archiviato: true }]))
    vi.mocked(pazientiApi.deArchivia).mockRejectedValue(new Error('500'))
    const wrapper = await montaView(true)
    await wrapper.get('[data-test="filtri-avanzati-toggle"]').trigger('click')
    await flushPromises()
    await wrapper.find('#filtro-mostra-archiviati').trigger('click')
    await flushPromises()

    await wrapper.find('[aria-label="Altre opzioni"]').trigger('click')
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="menu-de-archivia"]')?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(pazientiApi.deArchivia).toHaveBeenCalledWith('1')
    expect(toast.error).toHaveBeenCalledWith('Non è stato possibile completare l\'operazione.')
    wrapper.unmount()
  })

  it('i bottoni di paginazione richiamano cerca() con la pagina aggiornata', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue({
      contenuto: [pazienteEsempio], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 40, totalePagine: 2,
    })
    const wrapper = await montaView()
    vi.mocked(pazientiApi.cerca).mockClear()
    vi.mocked(pazientiApi.cerca).mockResolvedValue({
      contenuto: [pazienteEsempio], paginaCorrente: 1, dimensionePagina: 20, totaleElementi: 40, totalePagine: 2,
    })

    const successivo = wrapper.findAll('button').find((b) => b.text() === 'Successivo')
    await successivo?.trigger('click')
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ pagina: 1 }))
  })

  it('se la pagina corrente torna vuota (es. dopo aver archiviato l\'ultimo paziente), torna alla pagina precedente', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce({
      contenuto: [pazienteEsempio], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 21, totalePagine: 2,
    })
    const wrapper = await montaView(true)

    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce({
      contenuto: [pazienteEsempio], paginaCorrente: 1, dimensionePagina: 20, totaleElementi: 21, totalePagine: 2,
    })
    const successivo = wrapper.findAll('button').find((b) => b.text() === 'Successivo')
    await successivo?.trigger('click')
    await flushPromises()

    vi.mocked(pazientiApi.archivia).mockResolvedValue(undefined)
    vi.mocked(pazientiApi.cerca).mockClear()
    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce({
      contenuto: [], paginaCorrente: 1, dimensionePagina: 20, totaleElementi: 20, totalePagine: 1,
    })
    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce({
      contenuto: [pazienteEsempio], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 20, totalePagine: 1,
    })

    await wrapper.find('[aria-label="Altre opzioni"]').trigger('click')
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="menu-archivia"]')?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ pagina: 0 }))
    expect(wrapper.text()).toContain('Luca Verdi')
    wrapper.unmount()
  })

  it('il pulsante "Filtri" sta sulla riga della ricerca, conta i filtri attivi e dice se il pannello è aperto', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView()
    const filtri = wrapper.get('[data-test="filtri-avanzati-toggle"]')

    expect(filtri.element.parentElement?.querySelector('input[type="search"]')).not.toBeNull()
    expect(filtri.text()).toBe('Filtri')
    expect(filtri.attributes('aria-label')).toBeUndefined()
    expect(filtri.attributes('aria-expanded')).toBe('false')

    await filtri.trigger('click')
    expect(filtri.attributes('aria-expanded')).toBe('true')
    const picker = wrapper.findAllComponents(DatePicker)
    picker.find((c) => c.props('id') === 'data-ultima-visita-da')?.vm.$emit('update:modelValue', '1990-01-01')
    picker.find((c) => c.props('id') === 'data-ultima-visita-a')?.vm.$emit('update:modelValue', '1990-02-01')
    await flushPromises()
    await filtri.trigger('click')

    // Pannello chiuso: il numero resta leggibile sul pulsante.
    expect(filtri.attributes('aria-expanded')).toBe('false')
    expect(filtri.text()).toBe('Filtri · 2')
    expect(filtri.attributes('aria-label')).toBe('Filtri, 2 attivi')
    expect(wrapper.text()).not.toContain('Nessuno attivo')
  })

  it('in vista schede toglie il riquadro esterno, in tabella lo tiene solo dove si vede la tabella', async () => {
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([pazienteEsempio]))
    const tabella = await montaView()
    const inTabella = tabella.get('[data-test="riquadro-elenco"]').classes()
    expect(inTabella).toContain('md:border')
    expect(inTabella).not.toContain('border')
    const elenco = tabella.get('[data-test="schede-pazienti"]').classes()
    expect(elenco).not.toContain('p-3')
    expect(elenco).not.toContain('bg-(--bg)')
    tabella.unmount()

    localStorage.setItem('hexis.vista.pazienti', 'schede')
    const wrapper = await montaView()
    localStorage.removeItem('hexis.vista.pazienti')
    expect(wrapper.get('[data-test="riquadro-elenco"]').classes().filter((c) => /border|bg-|rounded/.test(c))).toEqual([])
    // La paginazione, senza il contenitore attorno, ha il suo riquadro.
    expect(wrapper.get('[data-test="paginazione"]').classes()).toEqual(expect.arrayContaining(['border', 'rounded-2xl']))
  })

  it.each([
    ['errore', () => vi.mocked(pazientiApi.cerca).mockRejectedValue(new Error('500'))],
    ['elenco vuoto', () => vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([]))],
    ['caricamento', () => vi.mocked(pazientiApi.cerca).mockReturnValue(new Promise(() => {}))],
  ])('anche in vista schede %s tiene il riquadro', async (_, prepara) => {
    prepara()
    localStorage.setItem('hexis.vista.pazienti', 'schede')
    const wrapper = await montaView()
    localStorage.removeItem('hexis.vista.pazienti')

    expect(wrapper.get('[data-test="riquadro-elenco"]').classes()).toEqual(expect.arrayContaining(['border', 'rounded-2xl', 'bg-(--surf)']))
  })

  it('dallo stato vuoto della ricerca «Cancella ricerca» ricarica tutto e riporta il cursore nel campo', async () => {
    vi.useFakeTimers()
    vi.mocked(pazientiApi.cerca).mockResolvedValueOnce(paginaCon([pazienteEsempio])).mockResolvedValueOnce(paginaCon([]))
      .mockResolvedValue(paginaCon([pazienteEsempio]))
    const wrapper = await montaView(true)
    const campo = wrapper.get<HTMLInputElement>('input[type="search"]')
    await campo.setValue('xyz')
    vi.advanceTimersByTime(300)
    await flushPromises()
    expect(wrapper.text()).toContain('Controlla come è scritto o prova con meno lettere.')
    expect(wrapper.text()).not.toContain('Pulisci filtri')

    await wrapper.findAll('button').find((b) => b.text() === 'Cancella ricerca')!.trigger('click')
    vi.advanceTimersByTime(300)
    await flushPromises()
    expect(campo.element.value).toBe('')
    expect(document.activeElement).toBe(campo.element)
    expect(wrapper.text()).toContain('Luca Verdi')
    wrapper.unmount()
  })

  it('se c\'è anche un filtro lo stato vuoto parla dei filtri', async () => {
    vi.useFakeTimers()
    vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([]))
    const wrapper = await montaView(false, '/pazienti?statoAccount=MAI_INVITATO')
    await wrapper.get('input[type="search"]').setValue('xyz')
    vi.advanceTimersByTime(300)
    await flushPromises()
    expect(wrapper.text()).toContain('Nessun risultato trovato')
    expect(wrapper.text()).toContain('Prova a modificare o a togliere i filtri.')
    expect(wrapper.text()).toContain('Pulisci filtri')
    expect(wrapper.text()).not.toContain('Cancella ricerca')
  })

  describe('eliminazione definitiva', () => {
    const archiviato = { ...pazienteEsempio, archiviato: true }

    it('?archiviati=1 apre la lista sugli archiviati e pulisce l\'indirizzo', async () => {
      vi.mocked(pazientiApi.cerca).mockClear()
      vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([archiviato]))
      const wrapper = await montaView(false, '/pazienti?archiviati=1')
      await flushPromises()
      expect(pazientiApi.cerca).toHaveBeenCalledTimes(1)
      expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ archiviato: true, pagina: 0 }))
      expect(wrapper.vm.$route.query).toEqual({})
      wrapper.unmount()
    })

    it('dopo l\'eliminazione ricarica la lista', async () => {
      vi.mocked(pazientiApi.cerca).mockResolvedValue(paginaCon([archiviato]))
      const wrapper = await montaView(false, '/pazienti?archiviati=1')
      await flushPromises()
      vi.mocked(pazientiApi.cerca).mockClear()
      wrapper.findComponent(PazienteRigaAzioni).vm.$emit('eliminato', archiviato)
      await flushPromises()
      expect(pazientiApi.cerca).toHaveBeenCalledTimes(1)
      wrapper.unmount()
    })

    it('se era l\'ultimo della pagina torna alla precedente', async () => {
      vi.mocked(pazientiApi.cerca).mockResolvedValue({ ...paginaCon([archiviato]), totaleElementi: 21, totalePagine: 2 })
      const wrapper = await montaView(false, '/pazienti?archiviati=1')
      await flushPromises()
      await wrapper.findAll('[data-test="paginazione"] button')[1]!.trigger('click')
      await flushPromises()
      expect(pazientiApi.cerca).toHaveBeenLastCalledWith(expect.objectContaining({ pagina: 1 }))
      vi.mocked(pazientiApi.cerca).mockClear()
      wrapper.findComponent(PazienteRigaAzioni).vm.$emit('eliminato', archiviato)
      await flushPromises()
      expect(pazientiApi.cerca).toHaveBeenCalledTimes(1)
      expect(pazientiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ pagina: 0 }))
      wrapper.unmount()
    })
  })
})
