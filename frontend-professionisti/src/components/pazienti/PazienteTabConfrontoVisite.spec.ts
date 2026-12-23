import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PazienteTabConfrontoVisite from './PazienteTabConfrontoVisite.vue'
import type { Visita } from '@/api/pazienti'

function monta(visite: Visita[]) {
  return mount(PazienteTabConfrontoVisite, { props: { visite } })
}

function plicometriaEsempio(overrides: Partial<NonNullable<Visita['plicometria']>> = {}): NonNullable<Visita['plicometria']> {
  return {
    protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
    plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
    plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
    percentualeGrassoCorporeo: 18.2, massaGrassaKg: 14.1, massaMagraKg: 63.4, fmi: 4.4, ffmi: 20.1,
    ...overrides,
  }
}

function circonferenzeEsempio(overrides: Partial<Visita['circonferenze']> = {}): Visita['circonferenze'] {
  return {
    vitaCm: 84, fianchiCm: 98, addomeCm: null, braccioRilassatoCm: null, cosciaCm: null,
    polpaccioCm: null, toraceCm: null, braccioContrattoCm: null, braccioRilassatoDominanteCm: null, braccioContrattoDominanteCm: null, cosciaDominanteCm: null, polpaccioDominanteCm: null,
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
    ...overrides,
  }
}

describe('PazienteTabConfrontoVisite', () => {
  it('mostra un messaggio se ci sono meno di due visite', () => {
    const wrapper = monta([visita()])
    expect(wrapper.text()).toContain('Servono almeno due visite')
  })

  it('confronta di default le ultime due visite, con la tabella divisa per sezioni', () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01', pesoKg: 84.5, bmi: 26.0 }),
      visita({ id: 'v2', dataVisita: '2026-06-01', pesoKg: 80.9, bmi: 24.9 }),
      visita({ id: 'v3', dataVisita: '2026-08-01', pesoKg: 78.4, bmi: 24.1 }),
    ])

    expect(wrapper.text()).toContain('Peso')
    expect(wrapper.text()).toContain('80,9')
    expect(wrapper.text()).toContain('78,4')
    expect(wrapper.text()).toContain('-2,5')
    expect(wrapper.text()).not.toContain('84,5')
    expect(wrapper.text()).toContain('BIA')
    expect(wrapper.text()).toContain('Dati non disponibili')
  })

  it('nasconde del tutto la sezione Plicometria quando nessuna delle due visite la ha registrata', () => {
    const wrapper = monta([visita({ id: 'v1' }), visita({ id: 'v2', dataVisita: '2026-02-01' })])
    expect(wrapper.text()).not.toContain('Plicometria')
  })

  it('nasconde del tutto la sezione Circonferenze quando nessuna delle due visite ha valori', () => {
    const wrapper = monta([visita({ id: 'v1' }), visita({ id: 'v2', dataVisita: '2026-02-01' })])
    expect(wrapper.text()).not.toContain('Circonferenze')
  })

  it('mostra i dati di plicometria quando almeno una visita li ha registrati', () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01', plicometria: null }),
      visita({ id: 'v2', dataVisita: '2026-02-01', plicometria: plicometriaEsempio() }),
    ])

    expect(wrapper.text()).toContain('% Massa grassa')
    expect(wrapper.text()).toContain('18,2')
  })

  it('mostra i dati di circonferenze quando almeno una visita ha valori', () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01' }),
      visita({ id: 'v2', dataVisita: '2026-02-01', circonferenze: circonferenzeEsempio() }),
    ])

    expect(wrapper.text()).toContain('Circonferenze')
    expect(wrapper.text()).toContain('Vita')
    expect(wrapper.text()).toContain('84,0')
  })

  it('aggiorna il confronto quando si cambia la visita selezionata', async () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01', pesoKg: 84.5 }),
      visita({ id: 'v2', dataVisita: '2026-06-01', pesoKg: 80.9 }),
      visita({ id: 'v3', dataVisita: '2026-08-01', pesoKg: 78.4 }),
    ])

    const selects = wrapper.findAll('select')
    await selects[0].setValue('0')
    await selects[1].setValue('1')

    expect(wrapper.text()).toContain('84,5')
    expect(wrapper.text()).toContain('80,9')
    expect(wrapper.text()).not.toContain('78,4')
  })

  it('mostra le variazioni in un colore neutro, qualunque sia l\'obiettivo', () => {
    for (const obiettivo of ['DIMAGRIMENTO', 'AUMENTO_PESO', 'MANTENIMENTO'] as const) {
      const wrapper = monta([
        visita({ id: 'v1', dataVisita: '2026-01-01', pesoKg: 80, bmi: 25 }),
        visita({ id: 'v2', dataVisita: '2026-02-01', pesoKg: 82, bmi: 25, obiettivo }),
      ])
      const tabella = wrapper.get('table').html()
      expect(tabella).toContain('+2,00 kg')
      expect(tabella).not.toContain('--danger')
      expect(tabella).not.toContain('--green')
    }
  })

  it('mostra "—" per l\'obiettivo in riga se non è cambiato tra le due visite', () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01', obiettivo: 'DIMAGRIMENTO' }),
      visita({ id: 'v2', dataVisita: '2026-02-01', obiettivo: 'DIMAGRIMENTO' }),
    ])

    expect(wrapper.text()).toContain('Obiettivo')
    expect(wrapper.text()).toContain('Dimagrimento')
    expect(wrapper.text()).not.toContain('Cambiato')
  })

  it('segnala l\'obiettivo cambiato tra le due visite', () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01', obiettivo: 'DIMAGRIMENTO' }),
      visita({ id: 'v2', dataVisita: '2026-02-01', obiettivo: 'IPERTROFIA' }),
    ])

    expect(wrapper.text()).toContain('Dimagrimento')
    expect(wrapper.text()).toContain('Ipertrofia')
    expect(wrapper.text()).toContain('Cambiato')
  })

  it('disegna la barra della variazione solo dove il valore c\'è in entrambe le visite ed è cambiato', () => {
    const wrapper = monta([
      visita({ id: 'v1', dataVisita: '2026-01-01', pesoKg: 80, plicometria: plicometriaEsempio(), circonferenze: circonferenzeEsempio() }),
      visita({ id: 'v2', dataVisita: '2026-02-01', pesoKg: 72, plicometria: null, circonferenze: circonferenzeEsempio({ vitaCm: 88.2 }) }),
    ])
    const barra = (etichetta: string) =>
      wrapper.findAll('tbody tr').find((r) => r.text().startsWith(etichetta))!.find('[data-test="confronto-barra"]')

    // Il peso scende del 10%, il massimo: mezza larghezza, a sinistra dello zero. La vita sale del 5%: metà, a destra.
    expect(barra('Peso (kg)').attributes('style')).toBe('right: 50%; width: 50%;')
    expect(barra('Vita').attributes('style')).toBe('left: 50%; width: 25%;')
    expect(barra('Fianchi').exists()).toBe(false)
    expect(barra('Massa magra (kg)').exists()).toBe(false)
  })
})
