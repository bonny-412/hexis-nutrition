import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import DatiVisitaForm from './DatiVisitaForm.vue'
import BiaCaricamento from './BiaCaricamento.vue'
import { Select, SelectTrigger } from '@/components/ui/select'
import type { Bia, Visita } from '@/api/pazienti'

// Persone e valori inventati, con la struttura dei file di BodyGram.
const COLONNE = ['Surname', 'Name', 'Height', 'ExamDate', 'ExamHour', 'Weight', 'Rz', 'Xc', 'FFM', 'TBW', 'ECW', 'FM', 'PA', 'BMR', 'SMM', 'aLST', 'lLST', 'BirthDate']
const ESAME: Record<string, string> = {
  Surname: 'Rossi', Name: 'Mario', Height: '180,4', ExamDate: '01/03/26', ExamHour: '10:30:00', Weight: '80,2', Rz: '452,3', Xc: '55,1',
  FFM: '65,7', TBW: '47,7', ECW: '18,7', FM: '14,5', PA: '6,9', BMR: '1.910,4', SMM: '35,3', aLST: '9,5', lLST: '27,3', BirthDate: '1990-01-01',
}
const csv = (...esami: Array<Record<string, string>>) =>
  [COLONNE.join(';'), ...esami.map((e) => COLONNE.map((c) => ({ ...ESAME, ...e })[c]).join(';'))].join('\n')

const DUE_ESAMI = csv({}, { ExamDate: '01/02/26', ExamHour: '09:00:00', Weight: '82', FM: '16,3' })
const MARIO = { nome: 'Mario', cognome: 'Rossi', dataNascita: '1990-01-01' }

const BIA_SALVATA: Bia = {
  origine: 'CSV', dataEsame: '2026-03-01', pesoEsameKg: 80.25, altezzaEsameCm: 180.4, rzOhm: 452.3, xcOhm: 55, angoloFase: 6.9,
  massaGrassaKg: 14.5, massaMagraKg: 65.7, massaMuscoloScheletricaKg: null, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7,
  metabolismoBasaleKcal: 1910.4, tessutoMagroBracciaKg: null, tessutoMagroGambeKg: null, idratazionePerc: 72.9, indiceNutrizionale: null,
}
const VISITA = {
  id: 'v1', dataVisita: '2026-03-01', altezzaCm: 180, pesoKg: 80.25, bmi: null, whr: null, whtr: null, mamcCm: null,
  circonferenze: {}, parteDominante: null, note: null, obiettivo: 'MANTENIMENTO', plicometria: null, tdee: null, bia: BIA_SALVATA,
} as unknown as Visita

type Form = VueWrapper<InstanceType<typeof DatiVisitaForm>>
let wrapper: Form

async function monta(props: Record<string, unknown> = {}): Promise<Form> {
  wrapper = mount(DatiVisitaForm, { props: { sesso: 'M', paziente: MARIO, dataSuggerita: '2026-03-01', ...props }, attachTo: document.body }) as Form
  await wrapper.findAll('button').find((b) => b.text().includes('Bioimpedenziometria'))!.trigger('click')
  return wrapper
}

async function carica(contenuto: BlobPart, nome = 'esame.csv') {
  const input = wrapper.find('input[type="file"]')
  Object.defineProperty(input.element, 'files', { value: [new File([contenuto], nome)], configurable: true })
  await input.trigger('change')
  await vi.waitFor(() => expect(wrapper.find('[data-test="bia-compilata"], [data-test="bia-errore"]').exists()).toBe(true))
  await flushPromises()
}

const valore = (id: string) => (wrapper.find(`#${id}`).element as HTMLInputElement).value
const selectEsame = () => wrapper.findAllComponents(Select).find((s) => s.findComponent(SelectTrigger).attributes('id') === 'bia-esame')!
const pulsante = (testo: string) => wrapper.findAll('button').find((b) => b.text() === testo)!
async function premiNelDialog(testo: string) {
  const b = [...document.querySelectorAll<HTMLButtonElement>('[role="alertdialog"] button')].find((x) => x.textContent?.trim() === testo)
  expect(b, `pulsante «${testo}» nella finestra`).toBeTruthy()
  b!.click()
  await flushPromises()
}

describe('BIA nel form della visita', () => {
  afterEach(() => {
    wrapper.unmount()
    document.body.innerHTML = ''
  })

  it('dal CSV riempie i campi, il peso e l’altezza, e restituisce i dati senza la persona', async () => {
    await monta()
    await carica(csv({}))

    expect(valore('bia-rzOhm')).toBe('452,3')
    expect(valore('bia-metabolismoBasaleKcal')).toBe('1910,4')
    expect(valore('bia-idratazionePerc')).toBe('')
    expect(valore('peso')).toBe('80,20')
    expect(valore('altezza')).toBe('180')
    expect(wrapper.find('[data-test="bia-avvisi"]').exists()).toBe(false)
    expect(wrapper.vm.valida()).toBe(true)
    const dati = wrapper.vm.ottieniDati()
    expect(dati.bia).toEqual({
      origine: 'CSV', dataEsame: '2026-03-01', pesoEsameKg: 80.2, altezzaEsameCm: 180.4, rzOhm: 452.3, xcOhm: 55.1, angoloFase: 6.9,
      massaGrassaKg: 14.5, massaMagraKg: 65.7, massaMuscoloScheletricaKg: 35.3, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7,
      metabolismoBasaleKcal: 1910.4, tessutoMagroBracciaKg: 9.5, tessutoMagroGambeKg: 27.3, idratazionePerc: null, indiceNutrizionale: null,
    })
    expect(JSON.stringify(dati)).not.toMatch(/Rossi|Mario|1990/)
  })

  it('idratazione e CHI si aggiungono a mano senza cambiare l’origine, anche incollati con il punto delle migliaia', async () => {
    await monta()
    await carica(csv({}))
    await wrapper.find('#bia-idratazionePerc').setValue('73,7')
    await wrapper.find('#bia-indiceNutrizionale').setValue('1.486,4')

    expect(wrapper.vm.ottieniDati().bia).toMatchObject({ origine: 'CSV', idratazionePerc: 73.7, indiceNutrizionale: 1486.4 })
  })

  it('una visita con BIA aperta e non toccata resta identica', async () => {
    await monta({ datiIniziali: VISITA })
    expect(wrapper.vm.modificato()).toBe(false)
    expect(wrapper.vm.ottieniDati().bia).toEqual(BIA_SALVATA)
    expect(wrapper.find('#bia-esame').exists()).toBe(false)

    await wrapper.find('#bia-massaGrassaKg').setValue('14,6')
    expect(wrapper.vm.modificato()).toBe(true)
  })

  it('anche con la sezione chiusa la BIA salvata non si perde', async () => {
    wrapper = mount(DatiVisitaForm, { props: { sesso: 'M', datiIniziali: VISITA } }) as Form
    expect(wrapper.vm.ottieniDati().bia).toEqual(BIA_SALVATA)
  })

  it('il peso già scritto resta, con un avviso che segue quello che si scrive', async () => {
    await monta()
    await wrapper.find('#peso').setValue('79')
    await carica(csv({}))

    expect(valore('peso')).toBe('79')
    expect(wrapper.find('[data-test="bia-avvisi"]').text()).toContain('80,2 kg')
    await wrapper.find('#peso').setValue('80,2')
    expect(wrapper.find('[data-test="bia-avvisi"]').exists()).toBe(false)
  })

  it('propone l’esame del giorno della visita; cambiandolo aggiorna i valori e il peso messo dalla BIA', async () => {
    await monta({ dataSuggerita: '2026-02-01' })
    await carica(DUE_ESAMI)
    expect(valore('bia-massaGrassaKg')).toBe('16,3')
    expect(valore('peso')).toBe('82,00')

    selectEsame().vm.$emit('update:modelValue', '0')
    await flushPromises()
    expect(valore('bia-massaGrassaKg')).toBe('14,5')
    expect(valore('peso')).toBe('80,20')
    expect(wrapper.find('[data-test="bia-avvisi"]').text()).toContain('1 mar 2026')
  })

  it('prima di sostituire valori corretti a mano chiede conferma', async () => {
    await monta({ dataSuggerita: '2026-02-01' })
    await carica(DUE_ESAMI)
    await wrapper.find('#bia-idratazionePerc').setValue('73')

    selectEsame().vm.$emit('update:modelValue', '0')
    await flushPromises()
    await premiNelDialog('Tieni i miei valori')
    expect(valore('bia-massaGrassaKg')).toBe('16,3')
    expect(selectEsame().props('modelValue')).toBe('1')

    selectEsame().vm.$emit('update:modelValue', '0')
    await flushPromises()
    await premiNelDialog('Sostituisci')
    expect(valore('bia-massaGrassaKg')).toBe('14,5')
    expect(valore('bia-idratazionePerc')).toBe('')
  })

  it('«Togli» svuota tutto, compreso il peso messo dalla BIA', async () => {
    await monta()
    await carica(csv({}))
    await pulsante('Togli').trigger('click')
    await flushPromises()

    expect(wrapper.vm.ottieniDati().bia).toBeUndefined()
    expect(valore('peso')).toBe('')
    expect(valore('altezza')).toBe('')
    expect(pulsante('Scegli il CSV').exists()).toBe(true)
  })

  it('a mano: resistenza e reattanza servono solo se c’è almeno un valore', async () => {
    await monta()
    await wrapper.find('#peso').setValue('80')
    await wrapper.find('#altezza').setValue('180')
    await pulsante('Inserisci a mano').trigger('click')
    expect(wrapper.vm.valida()).toBe(true)
    expect(wrapper.vm.ottieniDati().bia).toBeUndefined()

    await wrapper.find('#bia-rzOhm').setValue('500')
    expect(wrapper.vm.valida()).toBe(false)
    await flushPromises()
    expect(wrapper.find('#bia-errore-xcOhm').text()).toBe('La reattanza è obbligatoria.')

    await wrapper.find('#bia-xcOhm').setValue('60')
    expect(wrapper.find('#bia-errore-xcOhm').exists()).toBe(false)
    expect(wrapper.vm.valida()).toBe(true)
    expect(wrapper.vm.ottieniDati().bia).toMatchObject({ origine: 'MANUALE', dataEsame: null, rzOhm: 500, xcOhm: 60, massaGrassaKg: null })
  })

  it('segnala uscendo dal campo un valore fuori limite e l’acqua extracellulare oltre la totale', async () => {
    await monta()
    await carica(csv({}))
    await wrapper.find('#bia-angoloFase').setValue('69')
    await wrapper.find('#bia-angoloFase').trigger('blur')
    expect(wrapper.find('#bia-errore-angoloFase').text()).toContain('30')

    await wrapper.find('#bia-acquaExtracellulareL').setValue('50')
    await wrapper.find('#bia-acquaExtracellulareL').trigger('blur')
    expect(wrapper.find('#bia-errore-acquaExtracellulareL').text()).toContain('acqua totale')
    expect(wrapper.vm.valida()).toBe(false)

    await wrapper.find('#bia-acquaTotaleL').setValue('51')
    expect(wrapper.find('#bia-errore-acquaExtracellulareL').exists()).toBe(false)
  })

  it('dice quali valori mancano nel file finché non si scrivono, e quali numeri non tornano', async () => {
    await monta()
    await carica(csv({ SMM: '0', PA: '7,5' }))
    const avvisi = () => wrapper.find('[data-test="bia-avvisi"]').text()
    expect(avvisi()).toContain('Massa muscolo-scheletrica')
    expect(avvisi()).toContain('angolo di fase')
    await wrapper.find('#bia-massaMuscoloScheletricaKg').setValue('35')
    expect(avvisi()).not.toContain('Massa muscolo-scheletrica')
  })

  it.each([
    ['un PDF', '%PDF-1.4', 'referto.pdf', 'Serve il file CSV, non il PDF.'],
    ['un file con più pazienti', csv({}, { Name: 'Anna' }), 'gruppo.csv', 'contiene più pazienti'],
    ['un altro CSV', 'a;b\n1;2', 'altro.csv', 'Non riesco a leggere questo file.'],
    ['un file non UTF-8', new Uint8Array([0xe8, 0x3b, 0xff]), 'ansi.csv', 'Non riesco a leggere questo file.'],
    ['un file senza misure', csv({ Rz: '0' }), 'vuoto.csv', 'non ci sono esami con resistenza e reattanza'],
    ['un file enorme', 'x'.repeat(1024 * 1024 + 1), 'grande.csv', 'troppo grande'],
  ])('rifiuta %s e lascia inserire a mano', async (_caso, contenuto, nome, testo) => {
    await monta()
    await carica(contenuto, nome)
    expect(wrapper.find('[data-test="bia-errore"]').text()).toContain(testo)
    expect(pulsante('Inserisci a mano').exists()).toBe(true)
    expect(wrapper.vm.ottieniDati().bia).toBeUndefined()
  })

  it('un file sbagliato non tocca i valori già presenti', async () => {
    await monta()
    await carica(csv({}))
    const input = wrapper.find('input[type="file"]')
    Object.defineProperty(input.element, 'files', { value: [new File(['%PDF'], 'referto.pdf')], configurable: true })
    await input.trigger('change')
    await vi.waitFor(() => expect(wrapper.find('[data-test="bia-errore"]').exists()).toBe(true))
    expect(valore('bia-rzOhm')).toBe('452,3')
  })

  describe('file di un’altra persona', () => {
    it('lo dice e chiede conferma; dopo «Salva comunque» non lo richiede', async () => {
      await monta()
      await carica(csv({ Name: 'Anna' }))
      expect(wrapper.find('[data-test="bia-altra-persona"]').text()).toContain('Anna Rossi')

      const primo = wrapper.vm.confermaPersona()
      await flushPromises()
      await premiNelDialog('Controlla')
      expect(await primo).toBe(false)

      const secondo = wrapper.vm.confermaPersona()
      await flushPromises()
      await premiNelDialog('Salva comunque')
      expect(await secondo).toBe(true)
      expect(await wrapper.vm.confermaPersona()).toBe(true)
    })

    it('non chiede nulla se combacia, se non c’è un file o se è stato tolto', async () => {
      await monta()
      expect(await wrapper.vm.confermaPersona()).toBe(true)
      await carica(csv({}))
      expect(await wrapper.vm.confermaPersona()).toBe(true)
      await wrapper.setProps({ paziente: { ...MARIO, nome: 'Luca' } })
      expect(wrapper.find('[data-test="bia-altra-persona"]').exists()).toBe(true)
      await pulsante('Togli').trigger('click')
      await flushPromises()
      expect(await wrapper.vm.confermaPersona()).toBe(true)
    })

    it('finché l’anagrafica è incompleta non avvisa', async () => {
      await monta({ paziente: { nome: '', cognome: '', dataNascita: '' } })
      await carica(csv({}))
      expect(wrapper.find('[data-test="bia-altra-persona"]').exists()).toBe(false)
    })
  })

  it('trascinando più file ne chiede uno solo', async () => {
    await monta()
    const f = new File([csv({})], 'a.csv')
    await wrapper.findComponent(BiaCaricamento).find('[data-test="bia-zona"]').trigger('drop', { dataTransfer: { files: [f, f] } })
    await flushPromises()
    expect(wrapper.find('[data-test="bia-errore"]').text()).toContain('un file alla volta')
  })

  it.each([
    ['1.486,4', '1486,4', 1486.4],
    ['1.486', '1486', 1486],
    ['1740.5', '1740,5', 1740.5],
    ['480.5', '480,5', 480.5],
  ])('digitando «%s» un tasto alla volta resta %s', async (tasti, mostrato, salvato) => {
    await monta()
    await pulsante('Inserisci a mano').trigger('click')
    const campo = wrapper.find('#bia-metabolismoBasaleKcal')
    for (const tasto of tasti) await campo.setValue(valore('bia-metabolismoBasaleKcal') + tasto)
    expect(wrapper.vm.ottieniDati().bia!.metabolismoBasaleKcal).toBe(salvato)
    await campo.trigger('blur')
    expect(valore('bia-metabolismoBasaleKcal')).toBe(mostrato)
  })

  it('non accetta un metabolismo basale impossibile né taglia i decimali scritti con il punto', async () => {
    await monta()
    await pulsante('Inserisci a mano').trigger('click')
    await wrapper.find('#bia-metabolismoBasaleKcal').setValue('174')
    await wrapper.find('#bia-metabolismoBasaleKcal').trigger('blur')
    expect(wrapper.find('#bia-errore-metabolismoBasaleKcal').text()).toContain('300')
    await wrapper.find('#bia-angoloFase').setValue('6.94')
    await wrapper.find('#bia-angoloFase').trigger('blur')
    expect(valore('bia-angoloFase')).toBe('6,94')
    expect(wrapper.find('#bia-errore-angoloFase').exists()).toBe(true)
  })

  it('dice quanti esami del file non si leggono, invece di proporne un altro in silenzio', async () => {
    await monta()
    await carica(csv({ ExamDate: '2026-03-01' }, { ExamDate: '01/02/26' }))
    expect(wrapper.find('[data-test="bia-avvisi"]').text()).toContain('Un esame del file non si legge')
  })

  it('peso e altezza svuotati si riempiono di nuovo dall’esame', async () => {
    await monta()
    await carica(csv({}))
    await wrapper.find('#peso').setValue('')
    await wrapper.find('#altezza').setValue('')
    await pulsante('Togli').trigger('click')
    await carica(csv({}))
    expect([valore('peso'), valore('altezza')]).toEqual(['80,20', '180'])
  })
})
