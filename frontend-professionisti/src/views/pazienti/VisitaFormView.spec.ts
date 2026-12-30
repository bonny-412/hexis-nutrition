import { describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import { toast } from 'vue-sonner'
import VisitaFormView from './VisitaFormView.vue'
import SelezionaPazienteCombobox from '@/components/pazienti/SelezionaPazienteCombobox.vue'
import DatiVisitaForm from '@/components/pazienti/DatiVisitaForm.vue'
import * as pazientiApi from '@/api/pazienti'
import { ApiError, ErroreRete } from '@/api/client'
import type { Paziente, Visita } from '@/api/pazienti'

vi.mock('@/api/pazienti')
vi.mock('@/api/agenda', () => ({ elenco: vi.fn().mockResolvedValue([]) }))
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
      { path: '/pazienti/visite/nuova', name: 'visita-nuova-senza-paziente', component: VisitaFormView },
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: { template: '<div/>' } },
      { path: '/pazienti/:id/visite/nuova', name: 'visita-nuova', component: VisitaFormView },
      { path: '/pazienti/:id/visite/:visitaId', name: 'visita-dettaglio', component: { template: '<div/>' } },
      { path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: VisitaFormView },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
}

function pazienteEsempio(overrides: Partial<Paziente> = {}): Paziente {
  return {
    id: '1', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
    telefono: null, dataNascita: '1990-01-01', sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null,
    statoAccount: 'MAI_INVITATO', archiviato: false,
    obiettivoUltimaVisita: null, dataUltimaVisita: null,
    pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    ...overrides,
  }
}

function visitaEsempio(overrides: Partial<Visita> = {}): Visita {
  return {
    id: 'v1', dataVisita: '2026-06-01', altezzaCm: 178, pesoKg: 80, bmi: 25.2, whr: null, whtr: null, mamcCm: null,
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

async function monta(path: string) {
  const router = creaRouter()
  router.push(path)
  await router.isReady()
  const wrapper = mount(VisitaFormView, { global: { plugins: [router, createTestingPinia()] } })
  await flushPromises()
  return { wrapper, router }
}

describe('VisitaFormView', () => {
  it('con paziente noto dalla route mostra titolo "Nuova visita" e sottotitolo senza ultima visita se non ce ne sono', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])

    const { wrapper } = await monta('/pazienti/1/visite/nuova')

    expect(wrapper.text()).toContain('Nuova visita')
    expect(wrapper.text()).toContain('Luca Verdi')
    expect(wrapper.text()).not.toContain('ultima visita')
  })

  it('mostra "ultima visita" nel sottotitolo quando il paziente ne ha già una', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([visitaEsempio({ dataVisita: '2026-06-01', pesoKg: 82.5 })])

    const { wrapper } = await monta('/pazienti/1/visite/nuova')

    expect(wrapper.text()).toContain('ultima visita 01 giu 2026 con peso 82,50 kg')
  })

  it('in creazione precompila altezza e obiettivo con i valori dell\'ultima visita', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([visitaEsempio({ altezzaCm: 185, obiettivo: 'IPERTROFIA' })])

    const { wrapper } = await monta('/pazienti/1/visite/nuova')

    expect((wrapper.find('#altezza').element as HTMLInputElement).value).toBe('185')
    const form = wrapper.findComponent(DatiVisitaForm).vm as unknown as { ottieniDati(): Record<string, unknown> }
    expect(form.ottieniDati().obiettivo).toBe('IPERTROFIA')
  })

  it('in modalità modifica mostra "Modifica visita" e precompila il form con la visita esistente', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.dettaglioVisita).mockResolvedValue(visitaEsempio({ altezzaCm: 180, pesoKg: 90 }))

    const { wrapper } = await monta('/pazienti/1/visite/v1/modifica')

    expect(pazientiApi.dettaglioVisita).toHaveBeenCalledWith('1', 'v1')
    expect(wrapper.text()).toContain('Modifica visita')
    expect((wrapper.find('#altezza').element as HTMLInputElement).value).toBe('180')
  })

  it('senza paziente nella route mostra il selettore; dopo la selezione mostra il form', async () => {
    vi.mocked(pazientiApi.visite).mockResolvedValue([])

    const { wrapper } = await monta('/pazienti/visite/nuova')

    expect(wrapper.find('[data-test="input-cerca-paziente"]').exists()).toBe(true)
    expect(wrapper.find('#altezza').exists()).toBe(false)

    await wrapper.findComponent(SelezionaPazienteCombobox).vm.$emit('update:modelValue', pazienteEsempio())
    await flushPromises()

    expect(wrapper.find('#altezza').exists()).toBe(true)
    expect(wrapper.text()).toContain('Luca Verdi')
  })

  it('senza paziente nella route (arrivo dalla dashboard) mostra l\'invito a sceglierne uno e il link torna alla dashboard', async () => {
    const { wrapper } = await monta('/pazienti/visite/nuova')

    expect(wrapper.text()).toContain('Seleziona il paziente per cui registrare la nuova visita.')
    const link = wrapper.get('[data-test="link-indietro"]')
    expect(link.text()).toContain('Torna alla dashboard')
    expect(link.attributes('href')).toBe('/')
  })

  it('con paziente noto dalla route (creazione avviata dal dettaglio paziente) il link "indietro" torna al paziente', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])

    const { wrapper } = await monta('/pazienti/1/visite/nuova')

    const link = wrapper.get('[data-test="link-indietro"]')
    expect(link.text()).toContain('Torna al paziente')
    expect(link.attributes('href')).toBe('/pazienti/1')
  })

  it('in modalità modifica il link "indietro" torna al paziente', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.dettaglioVisita).mockResolvedValue(visitaEsempio())

    const { wrapper } = await monta('/pazienti/1/visite/v1/modifica')

    const link = wrapper.get('[data-test="link-indietro"]')
    expect(link.text()).toContain('Torna al paziente')
    expect(link.attributes('href')).toBe('/pazienti/1')
  })

  it('selezionando un paziente dal combobox, precompila altezza suggerita solo dopo il caricamento dell\'ultima visita (nessuna race condition)', async () => {
    vi.mocked(pazientiApi.visite).mockResolvedValue([visitaEsempio({ altezzaCm: 172 })])

    const { wrapper } = await monta('/pazienti/visite/nuova')

    await wrapper.findComponent(SelezionaPazienteCombobox).vm.$emit('update:modelValue', pazienteEsempio())
    await flushPromises()

    expect((wrapper.find('#altezza').element as HTMLInputElement).value).toBe('172')
  })

  it('invia la nuova visita e apre la pagina della visita', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.creaVisita).mockResolvedValue(visitaEsempio())

    const { wrapper, router } = await monta('/pazienti/1/visite/nuova')

    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.creaVisita).toHaveBeenCalledWith('1', expect.objectContaining({ altezzaCm: 178, pesoKg: 82.5 }), undefined, expect.any(String))
    expect(toast.success).toHaveBeenCalled()
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/1/visite/v1')
  })

  // Giro del 30/12/2026: da un modulo vuoto si finiva per registrare la visita due volte.
  it('dopo il salvataggio «Indietro» non riapre il modulo', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.creaVisita).mockResolvedValue(visitaEsempio())
    const router = creaRouter()
    await router.push('/pazienti/1')
    await router.push('/pazienti/1/visite/nuova')
    const wrapper = mount({ template: '<router-view />' }, { global: { plugins: [router, createTestingPinia()] } })
    await flushPromises()
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/1/visite/v1')
    router.back()
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/1')
  })

  // Verifica 3 prima del rilascio (28/11/2026), bug S4 e S7: se la risposta va persa, il nuovo tentativo manda la
  // stessa chiave (il backend restituisce la visita già creata invece di un doppione) e il messaggio parla di rete.
  it('dopo un errore di rete riprova con la stessa chiave di idempotenza e dice che le modifiche sono ancora lì', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.creaVisita).mockReset()
    vi.mocked(pazientiApi.creaVisita)
      .mockRejectedValueOnce(new ErroreRete(new TypeError('Failed to fetch')))
      .mockResolvedValueOnce(visitaEsempio())
    const { wrapper, router } = await monta('/pazienti/1/visite/nuova')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')

    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(toast.error).toHaveBeenCalledWith('Connessione al server non riuscita. Le modifiche sono ancora qui: riprova tra poco.')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    const chiavi = vi.mocked(pazientiApi.creaVisita).mock.calls.map((c) => c[3])
    expect(chiavi).toHaveLength(2)
    expect(chiavi[0]).toEqual(expect.any(String))
    expect(chiavi[1]).toBe(chiavi[0])
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/1/visite/v1')
  })

  // Difetto D1 del secondo giro (26/12/2026): il primo tentativo era riuscito e il peso è stato corretto dopo.
  it('se il primo tentativo era riuscito applica la correzione alla visita già creata', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.creaVisita).mockReset()
    vi.mocked(pazientiApi.creaVisita)
      .mockRejectedValueOnce(new ErroreRete(new TypeError('Failed to fetch')))
      .mockRejectedValueOnce(new ApiError(
        409,
        JSON.stringify({ codice: 'CREAZIONE_GIA_RIUSCITA', creato: { ...visitaEsempio(), id: 'gia-creata' } }),
        'CREAZIONE_GIA_RIUSCITA',
      ))
    vi.mocked(pazientiApi.aggiornaVisita).mockReset()
    vi.mocked(pazientiApi.aggiornaVisita).mockResolvedValue(visitaEsempio({ id: 'gia-creata' }))
    const { wrapper, router } = await monta('/pazienti/1/visite/nuova')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('68')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    await wrapper.find('#peso').setValue('86')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.aggiornaVisita).toHaveBeenCalledExactlyOnceWith('1', 'gia-creata', expect.objectContaining({ pesoKg: 86 }))
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/1/visite/gia-creata')
  })

  it('aggiorna la visita esistente e apre la pagina della visita', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.dettaglioVisita).mockResolvedValue(visitaEsempio())
    vi.mocked(pazientiApi.aggiornaVisita).mockResolvedValue(visitaEsempio())

    const { wrapper, router } = await monta('/pazienti/1/visite/v1/modifica')

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.aggiornaVisita).toHaveBeenCalledWith('1', 'v1', expect.any(Object))
    expect(router.currentRoute.value.fullPath).toBe('/pazienti/1/visite/v1')
  })

  it('mostra un errore se il paziente non viene trovato', async () => {
    vi.mocked(pazientiApi.dettaglio).mockRejectedValue(new ApiError(404, 'non trovato'))

    const { wrapper } = await monta('/pazienti/1/visite/nuova')

    expect(wrapper.text()).toContain('Paziente non trovato.')
  })

  it('con la BIA di un’altra persona non salva finché non si conferma', async () => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([])
    vi.mocked(pazientiApi.creaVisita).mockReset().mockResolvedValue(visitaEsempio())
    const router = creaRouter()
    router.push('/pazienti/1/visite/nuova')
    await router.isReady()
    const wrapper = mount(VisitaFormView, { global: { plugins: [router, createTestingPinia()] }, attachTo: document.body })
    await flushPromises()
    await wrapper.findAll('button').find((b) => b.text().includes('Bioimpedenziometria'))!.trigger('click')
    const input = wrapper.find('input[type="file"]')
    const testo = 'Name;Surname;ExamDate;Weight;Height;Rz;Xc;BirthDate\nAnna;Neri;01/03/26;80;180;500;60;1985-05-05'
    Object.defineProperty(input.element, 'files', { value: [new File([testo], 'esame.csv')], configurable: true })
    await input.trigger('change')
    await vi.waitFor(() => expect(wrapper.find('[data-test="bia-compilata"]').exists()).toBe(true))

    const premi = async (etichetta: string) => {
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      ;[...document.querySelectorAll<HTMLButtonElement>('[role="alertdialog"] button')].find((b) => b.textContent?.trim() === etichetta)!.click()
      await flushPromises()
    }
    await premi('Controlla')
    expect(pazientiApi.creaVisita).not.toHaveBeenCalled()

    await premi('Salva comunque')
    const corpo = vi.mocked(pazientiApi.creaVisita).mock.calls[0][1]
    expect(corpo.bia).toMatchObject({ origine: 'CSV', rzOhm: 500, xcOhm: 60 })
    expect(JSON.stringify(corpo)).not.toMatch(/Anna|Neri|1985/)
    wrapper.unmount()
  })

  it.each([
    ['?da=visita', '/pazienti/1/visite/v1', 'Torna alla visita'],
    ['', '/pazienti/1', 'Torna al paziente'],
  ])('dalla modifica aperta con «%s» il salvataggio apre la visita, il ritorno porta a %s', async (query, destinazione, etichetta) => {
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([visitaEsempio()])
    vi.mocked(pazientiApi.dettaglioVisita).mockResolvedValue(visitaEsempio())
    vi.mocked(pazientiApi.aggiornaVisita).mockResolvedValue(visitaEsempio())
    const salvata = await monta(`/pazienti/1/visite/v1/modifica${query}`)
    await salvata.wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(salvata.router.currentRoute.value.fullPath).toBe('/pazienti/1/visite/v1')

    const annullata = await monta(`/pazienti/1/visite/v1/modifica${query}`)
    const link = annullata.wrapper.get('[data-test="link-indietro"]')
    expect(link.text()).toBe(etichetta)
    await link.trigger('click')
    await flushPromises()
    expect(annullata.router.currentRoute.value.fullPath).toBe(destinazione)
  })

  it('il riepilogo della visita precedente riporta i valori principali della BIA', async () => {
    const bia = {
      origine: 'CSV', dataEsame: null, pesoEsameKg: 80, altezzaEsameCm: 178, rzOhm: 452, xcOhm: 55, angoloFase: 6.9, massaGrassaKg: 16, massaMagraKg: null,
      massaMuscoloScheletricaKg: null, acquaTotaleL: null, acquaExtracellulareL: null, metabolismoBasaleKcal: 1740,
      tessutoMagroBracciaKg: null, tessutoMagroGambeKg: null, idratazionePerc: null, indiceNutrizionale: null,
    } as const
    vi.mocked(pazientiApi.dettaglio).mockResolvedValue(pazienteEsempio())
    vi.mocked(pazientiApi.visite).mockResolvedValue([visitaEsempio({ bia })])
    const { wrapper } = await monta('/pazienti/1/visite/nuova')
    await wrapper.get('[data-test="apri-riepilogo"]').trigger('click')
    const blocco = wrapper.findAll('[data-test="blocco-visita"]').find((b) => b.text().startsWith('BIA'))!
    expect(blocco.text()).toMatch(/16,0 kg\s*20,0% del peso/)
    expect(blocco.findAll('dt').map((d) => d.text())).toEqual(['Massa grassa', 'Angolo di fase'])
  })
})
