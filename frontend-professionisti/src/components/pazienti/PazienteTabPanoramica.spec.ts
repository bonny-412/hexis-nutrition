import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import PazienteTabPanoramica from './PazienteTabPanoramica.vue'
import { prepareAndamento } from '@/utils/andamento'
import type { Paziente, Visita } from '@/api/pazienti'

function pazienteEsempio(overrides: Partial<Paziente> = {}): Paziente {
  return {
    id: '1', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
    telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null,
    statoAccount: 'MAI_INVITATO', archiviato: false,
    obiettivoUltimaVisita: null, dataUltimaVisita: null,
    pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
    ...overrides,
  }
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

const PLICOMETRIA: NonNullable<Visita['plicometria']> = {
  protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
  plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
  plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
  percentualeGrassoCorporeo: 18.2, massaGrassaKg: 14.1, massaMagraKg: 63.4, fmi: 4.4, ffmi: 20.1,
}
const CIRCONFERENZE: Visita['circonferenze'] = { ...visita().circonferenze, vitaCm: 84 }

const BIA: NonNullable<Visita['bia']> = {
  origine: 'CSV', dataEsame: '2026-06-01', pesoEsameKg: 80, altezzaEsameCm: 178, rzOhm: 452, xcOhm: 55, angoloFase: 6.9, massaGrassaKg: 16, massaMagraKg: 64,
  massaMuscoloScheletricaKg: null, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7, metabolismoBasaleKcal: 1740,
  tessutoMagroBracciaKg: null, tessutoMagroGambeKg: null, idratazionePerc: null, indiceNutrizionale: null,
}

function monta(
  visite: Visita[],
  props: Partial<{ visiteInCaricamento: boolean; erroreVisite: boolean; paziente: Paziente }> = {},
) {
  return mount(PazienteTabPanoramica, {
    props: {
      paziente: pazienteEsempio(),
      visiteInCaricamento: false,
      erroreVisite: false,
      visite,
      andamento: prepareAndamento(visite),
      ...props,
    },
    global: { stubs: { ChartContainer: true, RouterLink: RouterLinkStub } },
  })
}

describe('PazienteTabPanoramica', () => {
  it('mostra sempre il profilo del paziente, anche se lo storico visite non si è caricato', () => {
    const wrapper = monta([], {
      erroreVisite: true,
      paziente: pazienteEsempio({ nome: 'Marco', cognome: 'Bianchi', codiceFiscale: 'BNCMRC80A01H501U' }),
    })
    expect(wrapper.text()).toContain('Profilo')
    expect(wrapper.text()).toContain('BNCMRC80A01H501U')
  })

  it('raccoglie in una riga i campi del profilo non indicati', () => {
    const wrapper = monta([])
    expect(wrapper.find('[data-test="profilo-non-indicati"]').text()).toContain('telefono, cellulare')
  })

  it('mostra un errore se lo storico visite non si è caricato', () => {
    const wrapper = monta([], { erroreVisite: true })
    expect(wrapper.text()).toContain('Non è stato possibile caricare lo storico delle visite.')
  })

  it('mostra uno skeleton mentre le visite sono in caricamento', () => {
    const wrapper = monta([], { visiteInCaricamento: true })
    expect(wrapper.findAll('[data-test="andamento-chart-skeleton"]').length).toBe(2)
  })

  it('mostra lo stato vuoto quando non ci sono visite', () => {
    const wrapper = monta([])
    expect(wrapper.text()).toContain('Nessuna visita registrata')
    expect(wrapper.text()).toContain('Peso, composizione corporea e grafici dell\'andamento compaiono qui dalla prima visita.')
    expect(wrapper.find('[data-test="panoramica-prima-visita"]').exists()).toBe(true)
  })

  it('non ripete il BMI, già nella fascia, e senza plicometrie non mostra il grafico della composizione', () => {
    const wrapper = monta([visita({ dataVisita: '2026-06-01', pesoKg: 80 }), visita({ dataVisita: '2026-08-01', pesoKg: 77.5 })])

    expect(wrapper.text()).not.toContain('BMI')
    expect(wrapper.text()).not.toContain('Composizione corporea')
    expect(wrapper.text()).not.toContain('% Massa grassa')
  })

  it('con una sola visita e tutte le misure non disegna i grafici e non mostra il riquadro delle misure mancanti', () => {
    const wrapper = monta([visita({ dataVisita: '2026-06-01', plicometria: PLICOMETRIA, circonferenze: CIRCONFERENZE })])

    expect(wrapper.find('[data-test="andamento-una-visita"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="misure-mancanti"]').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('Composizione corporea')
    expect(wrapper.text()).toContain('18,20%')
    expect(wrapper.text()).toContain('63,40 kg')
  })

  it('mostra la nota del paziente, o un messaggio di assenza', () => {
    const senzaNota = monta([visita()], { paziente: pazienteEsempio({ note: null }) })
    expect(senzaNota.text()).toContain('Nessuna storia inserita per questo paziente.')

    const conNota = monta([visita()], { paziente: pazienteEsempio({ note: 'Lieve intolleranza al lattosio.' }) })
    expect(conNota.text()).toContain('Lieve intolleranza al lattosio.')
  })

  it('senza BIA non ne parla', () => {
    const wrapper = monta([visita({ plicometria: PLICOMETRIA, circonferenze: CIRCONFERENZE })])
    expect(wrapper.text()).not.toMatch(/BIA|bioimpedenziometria/i)
  })

  it('mostra il grafico con tutti gli esami e i valori dell\'ultimo, anche se l\'ultima visita non ha la BIA', () => {
    const wrapper = monta([
      visita({ id: 'a', dataVisita: '2026-05-01', bia: { ...BIA, massaGrassaKg: 18 } }),
      visita({ id: 'b', dataVisita: '2026-06-01', bia: BIA }),
      visita({ id: 'c', dataVisita: '2026-07-01' }),
    ])
    const card = wrapper.get('[data-test="visita-bia"]')
    expect(card.text()).toContain('Ultimo esame, visita del 1 giugno 2026')
    expect(card.text()).toContain('16,0 kg')
    expect(card.text()).not.toContain('18,0 kg')
    expect(card.findAll('[data-test="bia-punto"]')).toHaveLength(2)
    expect(card.findComponent(RouterLinkStub).props('to')).toBe('/pazienti/1/visite/b')
    expect(wrapper.get('[data-test="misure-mancanti"]').text()).not.toMatch(/BIA/)
  })

  it('mostra i dati reali di plicometria dell\'ultima visita quando presenti', () => {
    const wrapper = monta([
      visita({
        plicometria: {
          protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
          plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
          plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
          percentualeGrassoCorporeo: 18.2, massaGrassaKg: 14.1, massaMagraKg: 63.4, fmi: 4.4, ffmi: 20.1,
        },
      }),
    ])

    expect(wrapper.text()).toContain('Plicometria')
    expect(wrapper.text()).toContain('18,20%')
    expect(wrapper.text()).toContain('14,10 kg')
    expect(wrapper.text()).toContain('63,40 kg')
  })

  it('mostra le circonferenze valorizzate dell\'ultima visita e raccoglie in fondo quelle non rilevate', () => {
    const wrapper = monta([
      visita({
        circonferenze: {
          vitaCm: 84, fianchiCm: null, addomeCm: null, braccioRilassatoCm: null, cosciaCm: null,
          polpaccioCm: null, toraceCm: null, braccioContrattoCm: null, braccioRilassatoDominanteCm: null, braccioContrattoDominanteCm: null, cosciaDominanteCm: null, polpaccioDominanteCm: null,
        },
      }),
    ])

    expect(wrapper.text()).toContain('Vita')
    expect(wrapper.text()).toContain('84,0 cm')
    expect(wrapper.find('[data-test="circonferenze-non-rilevate"]').text()).toContain('Non rilevate: fianchi, addome, torace e arti')
  })

  describe('misure mancanti nell\'ultima visita', () => {
    const riquadro = (wrapper: ReturnType<typeof monta>) => wrapper.find('[data-test="misure-mancanti"]')

    it('le raccoglie in un solo riquadro che porta a modificare quella visita', () => {
      const wrapper = monta([visita({ id: 'v9', dataVisita: '2026-06-01' })])

      expect(wrapper.findAll('[data-test="misure-mancanti"]')).toHaveLength(1)
      expect(riquadro(wrapper).text()).toContain('Nella visita del 01 giu 2026 mancano plicometria e circonferenze.')
      expect(riquadro(wrapper).text()).toContain('I grafici dell\'andamento compaiono dalla seconda visita.')
      expect(wrapper.text()).not.toMatch(/BIA|bioimpedenziometria/i)
      expect(riquadro(wrapper).findComponent(RouterLinkStub).props('to')).toBe('/pazienti/1/visite/v9/modifica')
      expect(wrapper.find('[data-test="andamento-una-visita"]').exists()).toBe(false)
      expect(wrapper.find('[data-test="card-plicometria"]').exists()).toBe(false)
      expect(wrapper.find('[data-test="card-circonferenze"]').exists()).toBe(false)
    })

    it('nomina solo ciò che manca, e l\'unica card rimasta occupa tutta la larghezza', () => {
      const wrapper = monta([visita({ circonferenze: CIRCONFERENZE })])

      expect(riquadro(wrapper).text()).toContain('manca la plicometria.')
      expect(riquadro(wrapper).text()).not.toContain('circonferenze')
      expect(wrapper.find('[data-test="card-plicometria"]').exists()).toBe(false)
      const griglia = wrapper.find('[data-test="card-circonferenze"]').element.parentElement!
      expect(griglia.className).not.toContain('sm:grid-cols-2')

      const senzaCirconferenze = monta([visita({ plicometria: PLICOMETRIA })])
      expect(riquadro(senzaCirconferenze).text()).toContain('mancano le circonferenze.')
      expect(senzaCirconferenze.find('[data-test="card-circonferenze"]').exists()).toBe(false)
    })

    it('con un paziente archiviato dice cosa manca senza pulsante', () => {
      const wrapper = monta([visita()], { paziente: pazienteEsempio({ archiviato: true }) })

      expect(riquadro(wrapper).text()).toContain('mancano plicometria e circonferenze')
      expect(riquadro(wrapper).findComponent(RouterLinkStub).exists()).toBe(false)
      expect(riquadro(wrapper).find('button').exists()).toBe(false)
    })

    it('con due plicometrie il grafico resta e il riquadro parla solo dell\'ultima', () => {
      const wrapper = monta([
        visita({ id: 'v1', dataVisita: '2026-06-01', plicometria: PLICOMETRIA, circonferenze: CIRCONFERENZE }),
        visita({ id: 'v1b', dataVisita: '2026-07-01', plicometria: PLICOMETRIA }),
        visita({ id: 'v2', dataVisita: '2026-08-01' }),
      ])

      expect(wrapper.text()).toContain('Composizione corporea')
      expect(riquadro(wrapper).text()).toContain('Nella visita del 01 ago 2026 mancano')
      expect(riquadro(wrapper).text()).not.toContain('seconda visita')
      expect(riquadro(wrapper).findComponent(RouterLinkStub).props('to')).toBe('/pazienti/1/visite/v2/modifica')
    })
  })
})
