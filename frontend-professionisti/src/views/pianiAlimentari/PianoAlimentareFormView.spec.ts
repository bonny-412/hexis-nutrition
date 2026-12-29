import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import PianoAlimentareFormView from './PianoAlimentareFormView.vue'
import PianoNoteSheet from '@/components/pianiAlimentari/PianoNoteSheet.vue'
import * as api from '@/api/pianiAlimentari'
import * as apiPazienti from '@/api/pazienti'

vi.mock('@/api/pianiAlimentari')
vi.mock('@/api/pazienti')

const pianoVuoto = {
  id: 'piano1', pazienteId: 'p1', pazienteNomeCompleto: 'Mario Bianchi', pazienteNome: 'Mario', pazienteCognome: 'Bianchi', nome: 'Ipertrofia · fase 1',
  modalita: 'PASTI', stato: 'BOZZA', dataInizio: '2026-09-12', dataFine: '2026-12-12',
  obiettivoKcal: 2800, obiettivoKcalSuggerito: 2800, bmrCalcolato: 1806.45, tdeeCalcolato: 2800,
  formulaBmrUsata: 'MIFFLIN_ST_JEOR', sottoSogliaSicurezza: false,
  pasti: [
    { id: 'pasto1', giornoSettimana: 'LUNEDI', nome: 'Colazione', tipo: 'COLAZIONE', nota: null, ordine: 0, righe: [] },
  ],
  giorniMacroTarget: [], esempi: [],
}

const pianoMacro = {
  ...pianoVuoto,
  id: 'piano2', modalita: 'MACRO', pasti: [],
  giorniMacroTarget: [{ giornoSettimana: 'LUNEDI', kcalTarget: 2400, proteineTarget: 150, carboidratiTarget: 300, grassiTarget: 67 }],
}

const pianoEsempi = {
  ...pianoVuoto,
  id: 'piano3', modalita: 'ESEMPI', pasti: [], giorniMacroTarget: [],
  esempi: [{ id: 'es1', tipoPasto: 'COLAZIONE', nome: 'Colazione 1', ordine: 0, righe: [] }],
}

async function creaRouter(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: { template: '<div/>' } },
      { path: '/agenda', name: 'agenda', component: { template: '<div/>' } },
      { path: '/pazienti', name: 'pazienti', component: { template: '<div/>' } },
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: PianoAlimentareFormView },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: PianoAlimentareFormView },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
  router.push(path)
  await router.isReady()
  return router
}

describe('PianoAlimentareFormView', () => {
  beforeEach(() => {
    vi.mocked(api.dettaglio).mockResolvedValue(pianoVuoto as never)
    vi.mocked(api.crea).mockResolvedValue(pianoVuoto as never)
    vi.mocked(api.aggiorna).mockResolvedValue(pianoVuoto as never)
    vi.mocked(api.noteDelPiano).mockResolvedValue([])
    // Ultima visita del paziente, caricata da caricaPiano per il sottotitolo (vedi
    // sottotitoloVisita): nessuna di default, i singoli test la impostano se serve.
    vi.mocked(apiPazienti.visite).mockResolvedValue([])
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('carica un piano esistente da /piani-alimentari/:id e mostra il pasto già presente', async () => {
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalledWith('piano1'))
    await wrapper.vm.$nextTick()

    const nomePastoInput = wrapper.find('[data-test="card-pasto"] input').element as HTMLInputElement
    expect(nomePastoInput.value).toBe('Colazione')
    expect(wrapper.text()).toContain('Mario Bianchi')
  })

  it('aggiungere un pasto lo mostra nel giorno selezionato', async () => {
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    await wrapper.find('[data-test="aggiungi-pasto"]').trigger('click')

    expect(wrapper.findAll('[data-test="card-pasto"]')).toHaveLength(2)
  })

  it('aggiungere un alimento tramite il dialog lo mostra nella tabella del pasto', async () => {
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    await wrapper.find('[data-test="apri-aggiungi-alimento"]').trigger('click')
    await wrapper.findComponent({ name: 'AggiungiAlimentoDialog' }).vm.$emit('aggiunto', {
      alimentoId: 'a1', nome: 'Avena in fiocchi', kcal100g: 372, proteine100g: 12.9, carboidrati100g: 65,
      grassi100g: 6.5, zuccheri100g: 1.1, grammi: 60,
    })
    await wrapper.vm.$nextTick()

    expect(wrapper.text()).toContain('Avena in fiocchi')
  })

  it('mostra e permette di modificare i target macro del giorno selezionato', async () => {
    vi.mocked(api.dettaglio).mockResolvedValue(pianoMacro as never)
    const router = await creaRouter('/piani-alimentari/piano2')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    const campoKcal = wrapper.find('[data-test="macro-target-kcal"]')
    expect((campoKcal.element as HTMLInputElement).value).toBe('2400')
  })

  it('applica a tutti i giorni copia i target del giorno corrente sugli altri 6', async () => {
    vi.mocked(api.dettaglio).mockResolvedValue(pianoMacro as never)
    const router = await creaRouter('/piani-alimentari/piano2')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    await wrapper.find('[data-test="applica-a-tutti"]').trigger('click')
    await wrapper.findAll('[data-test="giorno-tab"]')[1].trigger('click') // Martedì
    await wrapper.vm.$nextTick()

    const campoKcal = wrapper.find('[data-test="macro-target-kcal"]')
    expect((campoKcal.element as HTMLInputElement).value).toBe('2400')
  })

  it('mostra le categorie di esempi e permette di aggiungerne uno nuovo', async () => {
    vi.mocked(api.dettaglio).mockResolvedValue(pianoEsempi as never)
    const router = await creaRouter('/piani-alimentari/piano3')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    const nomeEsempioInput = wrapper.find('[data-test="card-esempio"] input')
    expect((nomeEsempioInput.element as HTMLInputElement).value).toBe('Colazione 1')

    await wrapper.find('[data-test="nuovo-esempio-COLAZIONE"]').trigger('click')

    expect(wrapper.findAll('[data-test="card-esempio"]').length).toBeGreaterThanOrEqual(2)
  })

  it('mostra il suggerimento TDEE e un avviso se sotto la soglia di sicurezza', async () => {
    vi.mocked(api.dettaglio).mockResolvedValue({
      ...pianoVuoto, obiettivoKcalSuggerito: 1100, tdeeCalcolato: 1100, bmrCalcolato: 900,
      formulaBmrUsata: 'MIFFLIN_ST_JEOR', sottoSogliaSicurezza: true,
    } as never)
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router] } })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    // Il suggerimento (kcal) è mostrato come placeholder dell'input; formula e avviso soglia
    // sono scritti sotto il campo.
    const campoObiettivo = wrapper.find('[data-test="obiettivo-kcal-input"]').element as HTMLInputElement
    expect(campoObiettivo.placeholder).toBe('1100')
    expect(wrapper.find('[data-test="obiettivo-kcal-info"]').text()).toContain('sotto la soglia')
  })

  describe('calorie suggerite in un piano nuovo', () => {
    const paziente = { id: 'p1', nome: 'Mario', cognome: 'Rossi', dataNascita: '1990-01-01', sesso: 'M', stileDiVita: 'SEDENTARIO', archiviato: false }
    const visita = { id: 'v1', dataVisita: '2026-03-01', altezzaCm: 180, pesoKg: 80, obiettivo: 'MANTENIMENTO', plicometria: null, bia: null }

    async function apriNuovo(tdee: unknown) {
      vi.mocked(apiPazienti.dettaglio).mockResolvedValue(paziente as never)
      vi.mocked(apiPazienti.visite).mockResolvedValue([{ ...visita, tdee }] as never)
      vi.mocked(api.cerca).mockResolvedValue({ contenuto: [] } as never)
      const router = await creaRouter('/piani-alimentari/nuovo?pazienteId=p1')
      const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router, createTestingPinia()] } })
      await flushPromises()
      return {
        valore: (wrapper.find('[data-test="obiettivo-kcal-input"]').element as HTMLInputElement).value,
        spiegazione: wrapper.find('[data-test="obiettivo-kcal-info"]').text(),
      }
    }

    it('parte dal TDEE salvato nella visita e dice da dove viene', async () => {
      const { valore, spiegazione } = await apriNuovo({ bmrKcal: 2000, tdeeKcal: 3100.4, formula: 'BODYGRAM' })
      expect(valore).toBe('3100')
      expect(spiegazione).toContain('metabolismo basale di BodyGram')
      expect(spiegazione).not.toContain('sotto la soglia')
    })

    it('avvisa se il TDEE salvato è sotto la soglia', async () => {
      const { spiegazione } = await apriNuovo({ bmrKcal: 900, tdeeKcal: 1395, formula: 'BODYGRAM' })
      expect(spiegazione).toContain('sotto la soglia')
    })

    it('lo calcola come prima se la visita non ce l’ha', async () => {
      const { valore, spiegazione } = await apriNuovo(null)
      expect(valore).toBe('2100')
      expect(spiegazione).toContain('Mifflin-St Jeor')
    })
  })

  // "Attiva piano"/"Elimina" sono ora voci del menu "Altre opzioni" (icona), non più bottoni
  // diretti: il contenuto del DropdownMenu è teleportato in document.body (DropdownMenuPortal,
  // stesso motivo/pattern dell'AlertDialog già documentato sotto), va aperto con "opzioni-piano"
  // e raggiunto con document.querySelector, non wrapper.find — serve quindi attachTo: document.body.
  async function apriMenuOpzioni(wrapper: ReturnType<typeof mount>) {
    await wrapper.find('[data-test="opzioni-piano"]').trigger('click')
    await flushPromises()
  }

  it('attiva salva e poi chiama attiva, senza mostrare più il bottone su un piano già attivo', async () => {
    vi.mocked(api.attiva).mockResolvedValue(undefined as never)
    const pianoAttivato = { ...pianoVuoto, stato: 'ATTIVO' }
    vi.mocked(api.aggiorna).mockResolvedValue(pianoVuoto as never)
    vi.mocked(api.dettaglio)
      .mockResolvedValueOnce(pianoVuoto as never)
      .mockResolvedValueOnce(pianoAttivato as never)
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router] }, attachTo: document.body })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    document.querySelector<HTMLElement>('[data-test="attiva-piano"]')?.click()
    // Il piano di prova è vuoto: dal 28/11/2026 si chiede conferma prima di attivarlo.
    await vi.waitFor(() => expect(document.querySelector('[data-test="avviso-piano-vuoto"]')).not.toBeNull())
    document.querySelector<HTMLElement>('[data-test="conferma-attiva-piano"]')?.click()
    await vi.waitFor(() => expect(api.attiva).toHaveBeenCalledWith('piano1'))

    expect(api.aggiorna).toHaveBeenCalled()
  })

  it('se il salvataggio fallisce, attiva piano non chiama l\'API attiva (niente stato ambiguo)', async () => {
    vi.mocked(api.aggiorna).mockRejectedValueOnce(new Error('errore di rete'))
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router] }, attachTo: document.body })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    document.querySelector<HTMLElement>('[data-test="attiva-piano"]')?.click()
    await vi.waitFor(() => expect(document.querySelector('[data-test="conferma-attiva-piano"]')).not.toBeNull())
    document.querySelector<HTMLElement>('[data-test="conferma-attiva-piano"]')?.click()
    await vi.waitFor(() => expect(api.aggiorna).toHaveBeenCalled())
    await flushPromises()

    expect(api.attiva).not.toHaveBeenCalled()
  })

  it('elimina richiede conferma e poi chiama elimina', async () => {
    vi.mocked(api.elimina).mockResolvedValue(undefined as never)
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router] }, attachTo: document.body })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()

    await apriMenuOpzioni(wrapper)
    document.querySelector<HTMLElement>('[data-test="elimina-piano"]')?.click()
    await flushPromises()
    // Il contenuto dell'AlertDialog è teleportato in document.body: non raggiungibile con wrapper.find
    // (stessa convenzione di PazienteTabStoricoVisite.spec.ts / AlimentoRigaAzioni.spec.ts).
    document.querySelector<HTMLElement>('[data-test="conferma-elimina-piano"]')?.click()
    await flushPromises()

    await vi.waitFor(() => expect(api.elimina).toHaveBeenCalledWith('piano1'))
  })
  // --- Attivazione, salvataggio e stampa: decisioni di Andrea del 28/11/2026 ---

  const pianoConAlimenti = {
    ...pianoVuoto,
    // Tutta la settimana: con giorni vuoti l'attivazione chiede conferma.
    pasti: ['LUNEDI', 'MARTEDI', 'MERCOLEDI', 'GIOVEDI', 'VENERDI', 'SABATO', 'DOMENICA'].map((giornoSettimana, i) => ({
      id: `pasto${i + 1}`, giornoSettimana, nome: 'Colazione', tipo: 'COLAZIONE', nota: null, ordine: 0,
      righe: [{
        alimentoId: 'a1', nome: 'Avena in fiocchi', kcal100g: 372, proteine100g: 12.9, carboidrati100g: 65,
        grassi100g: 6.5, zuccheri100g: 1.1, fibre100g: null, ferro100mg: null, calcio100mg: null, acqua100g: null, grammi: 60,
      }],
    })),
  }
  const paginaPiani = (contenuto: unknown[]) =>
    ({ contenuto, paginaCorrente: 0, dimensionePagina: 5, totaleElementi: contenuto.length, totalePagine: 1 }) as never

  async function montaPiano(piano: unknown) {
    vi.mocked(api.dettaglio).mockResolvedValue(piano as never)
    vi.mocked(api.aggiorna).mockResolvedValue(piano as never)
    const router = await creaRouter('/piani-alimentari/piano1')
    const wrapper = mount(PianoAlimentareFormView, { global: { plugins: [router] }, attachTo: document.body })
    await vi.waitFor(() => expect(api.dettaglio).toHaveBeenCalled())
    await wrapper.vm.$nextTick()
    return wrapper
  }

  it('se il paziente ha già un piano attivo chiede conferma, dicendo che quello passerà a Concluso', async () => {
    vi.mocked(api.attiva).mockResolvedValue(undefined as never)
    vi.mocked(api.cerca).mockResolvedValue(paginaPiani([
      { id: 'altro', nome: 'Fase 0', stato: 'ATTIVO', dataInizio: '2026-08-01', dataFine: '2026-10-01' },
    ]))
    await montaPiano(pianoConAlimenti)

    document.querySelector<HTMLElement>('[data-test="attiva-piano"]')?.click()
    await vi.waitFor(() => expect(document.querySelector('[data-test="avviso-piano-attivo"]')).not.toBeNull())

    const avviso = document.querySelector('[data-test="avviso-piano-attivo"]')!.textContent ?? ''
    expect(avviso).toContain('Fase 0')
    expect(avviso).toContain('passerà a Concluso')
    expect(avviso).toContain('Ipertrofia · fase 1')
    expect(document.querySelector('[data-test="avviso-piano-vuoto"]')).toBeNull()
    expect(api.cerca).toHaveBeenCalledWith(expect.objectContaining({ pazienteId: 'p1', stato: 'ATTIVO' }))
    expect(api.attiva).not.toHaveBeenCalled()

    document.querySelector<HTMLElement>('[data-test="conferma-attiva-piano"]')?.click()
    await vi.waitFor(() => expect(api.attiva).toHaveBeenCalledWith('piano1'))
  })

  it('un piano con alimenti e nessun altro piano attivo si attiva senza conferma', async () => {
    vi.mocked(api.attiva).mockResolvedValue(undefined as never)
    vi.mocked(api.cerca).mockResolvedValue(paginaPiani([]))
    await montaPiano(pianoConAlimenti)

    document.querySelector<HTMLElement>('[data-test="attiva-piano"]')?.click()

    await vi.waitFor(() => expect(api.attiva).toHaveBeenCalledWith('piano1'))
    expect(document.querySelector('[data-test="conferma-attivazione"]')).toBeNull()
  })

  it('senza data di fine non apre la conferma né attiva, e dice che la data di fine è obbligatoria', async () => {
    vi.mocked(api.cerca).mockResolvedValue(paginaPiani([]))
    const wrapper = await montaPiano({ ...pianoConAlimenti, dataFine: null })

    document.querySelector<HTMLElement>('[data-test="attiva-piano"]')?.click()
    await flushPromises()

    expect(wrapper.find('#piano-errore-data-fine').text()).toBe('La data di fine è obbligatoria.')
    expect(api.cerca).not.toHaveBeenCalled()
    expect(api.attiva).not.toHaveBeenCalled()
    expect(document.querySelector('[data-test="conferma-attivazione"]')).toBeNull()
  })

  it('senza modifiche la barra mostra solo "Chiudi"; dopo il salvataggio dice "Salvato alle" e nasconde "Salva"', async () => {
    const wrapper = await montaPiano({ ...pianoConAlimenti, aggiornatoIl: '2026-11-20T12:00:00Z' })
    vi.mocked(api.aggiorna).mockResolvedValue({ ...pianoConAlimenti, aggiornatoIl: new Date().toISOString() } as never)
    const barra = () => wrapper.find('[data-test="barra-azioni-form"]')

    expect(barra().find('[data-test="btn-salva"]').exists()).toBe(false)
    expect(barra().find('[data-test="annulla-modifiche"]').text()).toBe('Chiudi')
    // Riaprendo il piano la barra dice già quando è stato salvato l'ultima volta (un altro giorno).
    expect(barra().find('[data-test="salvato-alle"]').text()).toMatch(/^Salvato il 20 nov alle \d{2}:\d{2}$/)

    await wrapper.find('[data-test="obiettivo-kcal-input"]').setValue('2500')
    expect(barra().find('[data-test="btn-salva"]').exists()).toBe(true)
    expect(barra().find('[data-test="annulla-modifiche"]').text()).toBe('Annulla')

    await barra().find('[data-test="btn-salva"]').trigger('click')
    await vi.waitFor(() => expect(api.aggiorna).toHaveBeenCalled())
    await flushPromises()

    expect(barra().find('[data-test="salvato-alle"]').text()).toMatch(/^Salvato alle \d{2}:\d{2}$/)
    expect(barra().find('[data-test="btn-salva"]').exists()).toBe(false)
    expect(barra().find('[data-test="annulla-modifiche"]').text()).toBe('Chiudi')
  })

  it('durante la stampa il titolo della pagina, cioè il nome del PDF, è "Piano alimentare - Paziente - Nome piano"', async () => {
    let titoloInStampa = ''
    const stampa = vi.spyOn(window, 'print').mockImplementation(() => { titoloInStampa = document.title })
    document.title = 'Hexis Nutrition'
    const wrapper = await montaPiano(pianoConAlimenti)

    await apriMenuOpzioni(wrapper)
    document.querySelector<HTMLElement>('[data-test="stampa-pdf"]')?.click()
    await flushPromises()

    expect(stampa).toHaveBeenCalled()
    expect(titoloInStampa).toBe('Piano alimentare - Mario Bianchi - Ipertrofia · fase 1')
    window.dispatchEvent(new Event('afterprint'))
    expect(document.title).toBe('Hexis Nutrition')
    stampa.mockRestore()
  })

  // --- Ritocchi alle schermate (21/12/2026) ---

  it('nel tema scuro i campi senza riquadro restano trasparenti: nome del piano, del pasto, dell\'esempio e note', async () => {
    const wrapper = await montaPiano(pianoConAlimenti)
    const pasto = wrapper.find('[data-test="card-pasto"]')
    for (const campo of [wrapper.find('textarea[aria-label="Nome del piano"]'), pasto.find('input[aria-label="Nome del pasto"]'), pasto.find('textarea')]) {
      expect(campo.classes()).toEqual(expect.arrayContaining(['dark:bg-transparent', 'disabled:bg-transparent', 'dark:disabled:bg-transparent']))
    }
    wrapper.unmount()

    const conEsempi = await montaPiano(pianoEsempi)
    for (const campo of [conEsempi.find('input[aria-label="Nome dell\'esempio"]'), conEsempi.find('[data-test="esempio-nota"]')]) {
      expect(campo.classes()).toEqual(expect.arrayContaining(['dark:bg-transparent', 'disabled:bg-transparent', 'dark:disabled:bg-transparent']))
    }
  })

  it('zuccheri, fibra, ferro, calcio e acqua stanno in una riga di testo che va a capo, senza riquadri', async () => {
    const riga = { ...pianoConAlimenti.pasti[0].righe[0], grammi: 100, zuccheri100g: 12, fibre100g: 7, ferro100mg: 3, calcio100mg: 120, acqua100g: 40 }
    // Il giorno selezionato all'apertura è lunedì, quello del pasto.
    const wrapper = await montaPiano({ ...pianoConAlimenti, pasti: [{ ...pianoConAlimenti.pasti[0], righe: [riga] }] })

    const micro = wrapper.find('[data-test="micro-giorno"]')
    const voci = micro.findAll('dt').map((dt, i) => [dt.text(), micro.findAll('dd')[i].text().replace(/\s+/g, ' ')])
    expect(voci).toEqual([['Zuccheri', '12 g'], ['Fibra', '7 g'], ['Ferro', '3 mg'], ['Calcio', '120 mg'], ['Acqua', '40 g']])
    expect(micro.classes()).toContain('flex-wrap')
    expect(micro.html()).not.toContain('border')
    expect(wrapper.findAll('[data-test="macro-card-giorno"] > div')).toHaveLength(4)
  })

  it('la fascia con partenza, obiettivo e fine piano è allineata a sinistra', async () => {
    const wrapper = await montaPiano(pianoConAlimenti)
    const fascia = wrapper.find('[data-test="fascia-piano"]')
    expect(fascia.classes()).toContain('justify-start')
    expect(fascia.classes().join(' ')).not.toContain('justify-center')
  })

  it('attivato il piano il pulsante sparisce e il fuoco passa a «Note»', async () => {
    vi.mocked(api.attiva).mockResolvedValue(undefined as never)
    vi.mocked(api.cerca).mockResolvedValue(paginaPiani([]))
    await montaPiano(pianoConAlimenti)
    vi.mocked(api.dettaglio).mockResolvedValue({ ...pianoConAlimenti, stato: 'ATTIVO' } as never)

    const attiva = document.querySelector<HTMLElement>('[data-test="attiva-piano"]')!
    attiva.focus()
    attiva.click()

    await vi.waitFor(() => expect(document.querySelector('[data-test="attiva-piano"]')).toBeNull())
    await vi.waitFor(() => expect(document.activeElement?.getAttribute('data-test')).toBe('apri-note'))
  })

  describe('giorni vuoti e attivazione dalla barra', () => {
    const trova = (nome: string) => document.querySelector<HTMLElement>(`[data-test="${nome}"]`)
    const senza = (...giorni: string[]) => ({ ...pianoConAlimenti, pasti: pianoConAlimenti.pasti.filter((p) => !giorni.includes(p.giornoSettimana)) })

    it.each([
      ['un giorno', senza('DOMENICA'), 'Domenica è vuoto.'],
      ['più giorni', senza('MARTEDI', 'SABATO', 'DOMENICA'), 'Martedì, sabato e domenica sono vuoti.'],
      ['più di tre', senza('LUNEDI', 'MARTEDI', 'SABATO', 'DOMENICA'), '4 giorni su 7 sono vuoti.'],
      ['i target macro', { ...pianoMacro, id: 'piano1' }, '6 giorni su 7 sono vuoti.'],
    ])('avvisa con %s senza contenuto, e si può attivare lo stesso', async (_caso, piano, frase) => {
      vi.mocked(api.attiva).mockClear().mockResolvedValue(undefined as never)
      vi.mocked(api.cerca).mockResolvedValue(paginaPiani([]))
      await montaPiano(piano)

      trova('attiva-piano')!.click()
      await vi.waitFor(() => expect(trova('avviso-piano-vuoto')).not.toBeNull())
      expect(trova('avviso-piano-vuoto')!.textContent).toBe(frase)
      expect(api.attiva).not.toHaveBeenCalled()

      trova('conferma-attiva-piano')!.click()
      await vi.waitFor(() => expect(api.attiva).toHaveBeenCalledWith('piano1'))
    })

    it('la bozza salvata si attiva anche dalla barra in fondo, che con modifiche in sospeso torna a Salva', async () => {
      vi.mocked(api.attiva).mockClear().mockResolvedValue(undefined as never)
      vi.mocked(api.cerca).mockResolvedValue(paginaPiani([]))
      const wrapper = await montaPiano(pianoConAlimenti)
      expect(trova('attiva-piano-barra')).not.toBeNull()

      await wrapper.find('[data-test="card-pasto"] input').setValue('Prima colazione')
      expect(trova('attiva-piano-barra')).toBeNull()
      expect(trova('btn-salva')).not.toBeNull()

      await wrapper.find('[data-test="card-pasto"] input').setValue('Colazione')
      await vi.waitFor(() => expect(trova('attiva-piano-barra')).not.toBeNull())
      trova('attiva-piano-barra')!.click()
      await vi.waitFor(() => expect(api.attiva).toHaveBeenCalledWith('piano1'))
    })

    it.each([
      ['attivo', { stato: 'ATTIVO' }],
      ['di un paziente archiviato', { pazienteArchiviato: true }],
      ['che comincia più avanti', { dataInizio: '2999-01-01', dataFine: '2999-02-01' }],
    ])('un piano %s non si attiva dalla barra', async (_caso, parziale) => {
      await montaPiano({ ...pianoConAlimenti, ...parziale })
      expect(trova('attiva-piano-barra')).toBeNull()
    })
  })

  it('un piano concluso mostra kcal e fine come testo, e si duplica dal riquadro', async () => {
    const wrapper = await montaPiano({ ...pianoConAlimenti, stato: 'CONCLUSO' })

    expect(wrapper.find('#obiettivo-kcal').exists()).toBe(false)
    expect(wrapper.get('[data-test="kcal-lettura"]').text()).toMatch(/Kcal al giorno\s*2800/)
    expect(wrapper.get('[data-test="fine-lettura"]').text()).toContain('12 dic 2026')
    expect(wrapper.get('[data-test="riquadro-sola-lettura"]').find('[data-test="duplica-piano-riquadro"]').exists()).toBe(true)

    await wrapper.get('[data-test="duplica-piano-riquadro"]').trigger('click')
    await vi.waitFor(() => expect(wrapper.vm.$router.currentRoute.value.query.duplicaDa).toBe('piano1'))
  })

  describe('paziente archiviato', () => {
    const trova = (nome: string) => document.querySelector<HTMLElement>(`[data-test="${nome}"]`)
    const archiviato = (stato: string) => ({ ...pianoConAlimenti, stato, pazienteArchiviato: true })

    it('il piano attivo si legge soltanto, e porta alla scheda per ripristinarlo', async () => {
      const wrapper = await montaPiano(archiviato('ATTIVO'))
      expect(trova('riquadro-sola-lettura')!.textContent).toContain('Paziente archiviato: ripristinalo per modificare il piano.')
      expect(trova('link-scheda-archiviato')!.getAttribute('href')).toBe('/pazienti/p1')
      await apriMenuOpzioni(wrapper)
      expect(trova('duplica-piano')).toBeNull()
      expect(trova('elimina-piano')).toBeNull()
    })

    it('le note si leggono ma non si aggiungono né si eliminano', async () => {
      const wrapper = await montaPiano(archiviato('ATTIVO'))
      trova('link-note')!.click()
      await flushPromises()
      expect(wrapper.getComponent(PianoNoteSheet).props('modificabile')).toBe(false)
      expect(trova('modulo-nota')).toBeNull()
    })

    it('una bozza non si attiva né si elimina, e non ha note da vedere', async () => {
      const wrapper = await montaPiano(archiviato('BOZZA'))
      expect(trova('attiva-piano')).toBeNull()
      expect(trova('link-note')).toBeNull()
      await apriMenuOpzioni(wrapper)
      expect(trova('elimina-piano')).toBeNull()
    })

    it('un piano concluso dice di ripristinare il paziente per duplicarlo', async () => {
      await montaPiano(archiviato('CONCLUSO'))
      expect(trova('riquadro-sola-lettura')!.textContent).toContain('Il paziente è archiviato: ripristinalo per duplicare il piano.')
      expect(trova('duplica-piano-riquadro')).toBeNull()
    })

    it('con il paziente non archiviato non cambia nulla', async () => {
      const wrapper = await montaPiano({ ...pianoConAlimenti, pazienteArchiviato: false })
      expect(trova('riquadro-sola-lettura')).toBeNull()
      expect(trova('attiva-piano')).not.toBeNull()
      await apriMenuOpzioni(wrapper)
      expect(trova('duplica-piano')).not.toBeNull()
      expect(trova('elimina-piano')).not.toBeNull()
    })
  })
})
