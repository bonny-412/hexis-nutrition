import { describe, expect, it, vi, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import { toast } from 'vue-sonner'
import PazienteNuovoView from './PazienteNuovoView.vue'
import { DatePicker } from '@/components/ui/date-picker'
import { Select, SelectTrigger } from '@/components/ui/select'
import * as pazientiApi from '@/api/pazienti'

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
      { path: '/pazienti', name: 'pazienti', component: { template: '<div/>' } },
      { path: '/pazienti/nuovo', name: 'paziente-nuovo', component: PazienteNuovoView },
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: { template: '<div/>' } },
      { path: '/alimenti', name: 'alimenti', component: { template: '<div/>' } },
      { path: '/piani-alimentari', name: 'piani-alimentari', component: { template: '<div/>' } },
      { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: { template: '<div/>' } },
      { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ],
  })
}

function oggiIso(): string {
  return new Date().toISOString().slice(0, 10)
}

async function selezionaDataNascita(wrapper: ReturnType<typeof mount>, valore: string) {
  const dataNascitaPicker = wrapper
    .findAllComponents(DatePicker)
    .find((c) => c.props('id') === 'data-nascita')
  await dataNascitaPicker?.vm.$emit('update:modelValue', valore)
  await wrapper.vm.$nextTick()
}

async function selezionaSelect(wrapper: ReturnType<typeof mount>, triggerId: string, valore: string) {
  const select = wrapper.findAllComponents(Select).find((s) => s.findComponent(SelectTrigger).attributes('id') === triggerId)
  await select?.vm.$emit('update:modelValue', valore)
  await wrapper.vm.$nextTick()
}

describe('PazienteNuovoView', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('calcola e mostra l\'età in automatico quando si seleziona la data di nascita, come testo e non come campo', async () => {
    vi.setSystemTime(new Date('2026-09-01'))
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await selezionaDataNascita(wrapper, '2000-01-15')

    expect(wrapper.find('#eta').text()).toBe('26 anni')
    expect(wrapper.find('input#eta').exists()).toBe(false)
  })

  // Difetto D8 del secondo giro (26/12/2026): l'errore compariva solo al salvataggio.
  it('segnala una data di nascita futura appena è completa, e toglie l\'errore quando si corregge', async () => {
    vi.setSystemTime(new Date('2026-12-26'))
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })
    const errore = () => wrapper.find('#nuovo-paziente-errore-data-nascita')

    await wrapper.find('#data-nascita').setValue('01012030')
    await flushPromises()
    expect(errore().text()).toBe('Inserisci una data di nascita valida, non futura.')

    await wrapper.find('#data-nascita').setValue('01012000')
    await flushPromises()
    expect(errore().exists()).toBe(false)
  })

  it('crea il paziente con i dati anagrafici e della visita, poi naviga al suo dettaglio', async () => {
    vi.mocked(pazientiApi.crea).mockResolvedValue({
      id: '42', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
      telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null, statoAccount: 'MAI_INVITATO', archiviato: false,
      obiettivoUltimaVisita: null, dataUltimaVisita: null,
      pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    })
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Luca')
    await wrapper.find('#cognome').setValue('Verdi')
    await wrapper.find('#codice-fiscale').setValue('rssmra80a01h501u')
    await wrapper.find('#email').setValue('luca@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await selezionaSelect(wrapper, 'sesso', 'M')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).toHaveBeenCalledWith({
      nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
      telefono: undefined, dataNascita: '1990-05-20', sesso: 'M', lavoro: undefined, stileDiVita: undefined, note: undefined,
      visita: {
        dataVisita: oggiIso(), altezzaCm: 178, pesoKg: 82.5,
        circonferenzaVitaCm: undefined, circonferenzaFianchiCm: undefined, circonferenzaAddomeCm: undefined,
        circonferenzaBraccioRilassatoCm: undefined, circonferenzaCosciaCm: undefined, circonferenzaPolpaccioCm: undefined,
        circonferenzaToraceCm: undefined, circonferenzaBraccioContrattoCm: undefined,
        note: undefined, obiettivo: 'MANTENIMENTO', plicometria: undefined,
      },
    }, expect.any(String))
    expect(router.currentRoute.value.path).toBe('/pazienti/42')
    expect(toast.success).toHaveBeenCalledWith('Paziente creato.')
  })

  it('invia tutte le circonferenze della visita con i valori corretti nei rispettivi campi', async () => {
    vi.mocked(pazientiApi.crea).mockResolvedValue({
      id: '43', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
      telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null, statoAccount: 'MAI_INVITATO', archiviato: false,
      obiettivoUltimaVisita: null, dataUltimaVisita: null,
      pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    })
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Luca')
    await wrapper.find('#cognome').setValue('Verdi')
    await wrapper.find('#codice-fiscale').setValue('RSSMRA80A01H501U')
    await wrapper.find('#email').setValue('luca@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await selezionaSelect(wrapper, 'sesso', 'M')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')

    const accordionCirconferenze = wrapper.findAll('button').find((b) => b.text().includes('Circonferenze'))
    await accordionCirconferenze?.trigger('click')
    await flushPromises()

    await wrapper.find('#circonferenza-vita').setValue('90,10')
    await wrapper.find('#circonferenza-fianchi').setValue('91,2')
    await wrapper.find('#circonferenza-addome').setValue('92,3')
    await wrapper.find('#circonferenza-braccio-rilassato').setValue('93,4')
    await wrapper.find('#circonferenza-coscia').setValue('94,5')
    await wrapper.find('#circonferenza-polpaccio').setValue('95,6')
    await wrapper.find('#circonferenza-torace').setValue('97,8')
    await wrapper.find('#circonferenza-braccio-contratto').setValue('98,9')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).toHaveBeenCalledWith({
      nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
      telefono: undefined, dataNascita: '1990-05-20', sesso: 'M', lavoro: undefined, stileDiVita: undefined, note: undefined,
      visita: {
        dataVisita: oggiIso(), altezzaCm: 178, pesoKg: 82.5,
        circonferenzaVitaCm: 90.1, circonferenzaFianchiCm: 91.2, circonferenzaAddomeCm: 92.3,
        circonferenzaBraccioRilassatoCm: 93.4, circonferenzaCosciaCm: 94.5, circonferenzaPolpaccioCm: 95.6,
        circonferenzaToraceCm: 97.8, circonferenzaBraccioContrattoCm: 98.9,
        note: undefined, obiettivo: 'MANTENIMENTO', plicometria: undefined,
      },
    }, expect.any(String))
  })

  it('mostra un errore se la creazione fallisce', async () => {
    vi.mocked(pazientiApi.crea).mockRejectedValue(new Error('email duplicata'))
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Luca')
    await wrapper.find('#cognome').setValue('Verdi')
    await wrapper.find('#codice-fiscale').setValue('RSSMRA80A01H501U')
    await wrapper.find('#email').setValue('luca@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await selezionaSelect(wrapper, 'sesso', 'M')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(toast.error).toHaveBeenCalledWith('Non è stato possibile creare il paziente. Controlla i dati e riprova.')
  })

  it('non invia la richiesta e mostra gli errori sotto i campi obbligatori vuoti', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Il nome è obbligatorio.')
    expect(wrapper.text()).toContain('Il cognome è obbligatorio.')
    expect(wrapper.text()).toContain('Il codice fiscale è obbligatorio.')
    expect(wrapper.text()).toContain("L'email è obbligatoria.")
    expect(wrapper.text()).toContain('La data di nascita è obbligatoria.')
    expect(wrapper.text()).toContain("L'altezza è obbligatoria.")
    expect(wrapper.text()).toContain('Il peso è obbligatorio.')
    expect(wrapper.text()).toContain('Il sesso è obbligatorio.')
  })

  it('non invia la richiesta se manca la data di nascita, e l\'errore sparisce non appena viene selezionata', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario')
    await wrapper.find('#cognome').setValue('Rossi')
    await wrapper.find('#email').setValue('mario@example.com')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('La data di nascita è obbligatoria.')

    await selezionaDataNascita(wrapper, '1990-05-20')

    expect(wrapper.text()).not.toContain('La data di nascita è obbligatoria.')
  })

  it('non invia la richiesta se manca il sesso, e l\'errore sparisce non appena viene selezionato', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario')
    await wrapper.find('#cognome').setValue('Rossi')
    await wrapper.find('#email').setValue('mario@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Il sesso è obbligatorio.')

    await selezionaSelect(wrapper, 'sesso', 'ALTRO')

    expect(wrapper.text()).not.toContain('Il sesso è obbligatorio.')
  })

  it('blocca a video i caratteri non ammessi mentre si digita (nome, telefono, peso)', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario1//asd')
    await wrapper.find('#telefono').setValue('1212121212121212121266//////asjkajskjaks')
    await wrapper.find('#peso').setValue('82abc,5xy')

    expect((wrapper.find('#nome').element as HTMLInputElement).value).toBe('Marioasd')
    expect((wrapper.find('#telefono').element as HTMLInputElement).value).toBe('1212121212')
    expect((wrapper.find('#peso').element as HTMLInputElement).value).toBe('82,5')
  })

  it('blocca a video un carattere non ammesso anche digitandolo un tasto alla volta', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    const nome = wrapper.find('#nome')
    const nomeEl = nome.element as HTMLInputElement

    nomeEl.value = '1'
    await nome.trigger('input')
    expect(nomeEl.value).toBe('')

    nomeEl.value = nomeEl.value + '2'
    await nome.trigger('input')
    expect(nomeEl.value).toBe('')

    nomeEl.value = nomeEl.value + 'M'
    await nome.trigger('input')
    expect(nomeEl.value).toBe('M')

    const peso = wrapper.find('#peso')
    const pesoEl = peso.element as HTMLInputElement
    pesoEl.value = 'x'
    await peso.trigger('input')
    expect(pesoEl.value).toBe('')
  })

  it('non invia la richiesta e mostra l\'errore se il telefono ha meno di 10 cifre', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario')
    await wrapper.find('#cognome').setValue('Rossi')
    await wrapper.find('#email').setValue('mario@example.com')
    await wrapper.find('#telefono').setValue('123')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Il telefono deve contenere 10 cifre numeriche.')
  })

  it('non invia la richiesta e mostra l\'errore se il codice fiscale non ha 16 caratteri', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario')
    await wrapper.find('#cognome').setValue('Rossi')
    await wrapper.find('#codice-fiscale').setValue('RSSMRA80A01')
    await wrapper.find('#email').setValue('mario@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await selezionaSelect(wrapper, 'sesso', 'M')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Il codice fiscale deve avere 16 caratteri alfanumerici.')
  })

  it('mette in maiuscolo la prima lettera di nome, cognome e lavoro mentre si digita', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('mario')
    await wrapper.find('#cognome').setValue('rossi')
    await wrapper.find('#lavoro').setValue('impiegato')

    expect((wrapper.find('#nome').element as HTMLInputElement).value).toBe('Mario')
    expect((wrapper.find('#cognome').element as HTMLInputElement).value).toBe('Rossi')
    expect((wrapper.find('#lavoro').element as HTMLInputElement).value).toBe('Impiegato')
  })

  it('fa sparire l\'errore di un campo obbligatorio non appena viene compilato correttamente', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('Il nome è obbligatorio.')

    await wrapper.find('#nome').setValue('Mario')

    expect(wrapper.text()).not.toContain('Il nome è obbligatorio.')
  })

  it('include la plicometria nel payload quando protocollo e pliche sono compilati', async () => {
    vi.mocked(pazientiApi.crea).mockResolvedValue({
      id: '44', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
      telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null, statoAccount: 'MAI_INVITATO', archiviato: false,
      obiettivoUltimaVisita: null, dataUltimaVisita: null,
      pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    })
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Luca')
    await wrapper.find('#cognome').setValue('Verdi')
    await wrapper.find('#codice-fiscale').setValue('RSSMRA80A01H501U')
    await wrapper.find('#email').setValue('luca@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await selezionaSelect(wrapper, 'sesso', 'M')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')

    const accordionPlicometria = wrapper.findAll('button').find((b) => b.text().includes('Plicometria'))
    await accordionPlicometria?.trigger('click')
    await flushPromises()

    await selezionaSelect(wrapper, 'protocollo-plico', 'FAULKNER_4')
    await wrapper.find('#plica-tricipitale').setValue('10,00')
    await wrapper.find('#plica-sottoscapolare').setValue('10,00')
    await wrapper.find('#plica-soprailiaca').setValue('10,00')
    await wrapper.find('#plica-addominale').setValue('10,00')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).toHaveBeenCalled()
    const richiesta = vi.mocked(pazientiApi.crea).mock.calls[0][0]
    expect(richiesta.visita.plicometria).toMatchObject({
      protocollo: 'FAULKNER_4',
      plicaTricipitaleMm: 10,
      plicaSottoscapolareMm: 10,
      plicaSoprailiacaMm: 10,
      plicaAddominaleMm: 10,
    })
  })

  it('permette di riportare il tipo lavoro allo stato non selezionato', async () => {
    vi.mocked(pazientiApi.crea).mockResolvedValue({
      id: '45', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
      telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null, statoAccount: 'MAI_INVITATO', archiviato: false,
      obiettivoUltimaVisita: null, dataUltimaVisita: null,
      pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    })
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Luca')
    await wrapper.find('#cognome').setValue('Verdi')
    await wrapper.find('#codice-fiscale').setValue('RSSMRA80A01H501U')
    await wrapper.find('#email').setValue('luca@example.com')
    await selezionaDataNascita(wrapper, '1990-05-20')
    await selezionaSelect(wrapper, 'sesso', 'M')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')

    await selezionaSelect(wrapper, 'tipo-lavoro', 'ATTIVO')
    await selezionaSelect(wrapper, 'tipo-lavoro', '__seleziona__')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(pazientiApi.crea).toHaveBeenCalledWith(expect.objectContaining({ stileDiVita: undefined }), expect.any(String))
  })

  it('annulla con form vuoto naviga subito senza chiedere conferma', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('[data-test="btn-annulla"]').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/pazienti')
    expect(document.body.textContent).not.toContain('Uscire senza salvare?')
  })

  it('annulla con dati inseriti chiede conferma e non naviga se si sceglie di continuare', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario')
    await wrapper.find('[data-test="btn-annulla"]').trigger('click')
    await flushPromises()

    expect(document.body.textContent).toContain('Uscire senza salvare?')

    document.querySelector<HTMLElement>('[data-test="conferma-annulla-continua"]')?.click()
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/pazienti/nuovo')
  })

  it('annulla con dati inseriti naviga via se si conferma l\'uscita', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('[data-test="btn-annulla"]').trigger('click')
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-annulla-esci"]')?.click()
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/pazienti')
  })

  it('annulla con dati inseriti solo nel sotto-form plicometria chiede comunque conferma', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    const accordionPlicometria = wrapper.findAll('button').find((b) => b.text().includes('Plicometria'))
    await accordionPlicometria?.trigger('click')
    await flushPromises()

    await selezionaSelect(wrapper, 'protocollo-plico', 'FAULKNER_4')
    await wrapper.find('[data-test="btn-annulla"]').trigger('click')
    await flushPromises()

    expect(document.body.textContent).toContain('Uscire senza salvare?')
  })

  it('fa sparire l\'errore di formato di un campo non appena viene corretto', async () => {
    const router = creaRouter()
    router.push('/pazienti/nuovo')
    await router.isReady()
    const wrapper = mount(PazienteNuovoView, { global: { plugins: [router, createTestingPinia()] } })

    await wrapper.find('#nome').setValue('Mario')
    await wrapper.find('#cognome').setValue('Rossi')
    await wrapper.find('#email').setValue('mario@example.com')
    await wrapper.find('#telefono').setValue('123')
    await wrapper.find('#altezza').setValue('178')
    await wrapper.find('#peso').setValue('82,5')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('Il telefono deve contenere 10 cifre numeriche.')

    await wrapper.find('#telefono').setValue('1234567890')

    expect(wrapper.text()).not.toContain('Il telefono deve contenere 10 cifre numeriche.')
  })
})
