import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import PercorsoPaziente from './PercorsoPaziente.vue'
import PercorsoCurva from './PercorsoCurva.vue'
import * as pianiApi from '@/api/pianiAlimentari'
import type { Paziente, Visita } from '@/api/pazienti'
import { prepareAndamento } from '@/utils/andamento'

vi.mock('@/api/pianiAlimentari')

beforeEach(() => {
  vi.useFakeTimers({ now: new Date('2026-12-22T10:00:00'), toFake: ['Date'] })
  vi.mocked(pianiApi.cerca).mockResolvedValue({ contenuto: [], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 0, totalePagine: 0 })
})
afterEach(() => {
  vi.useRealTimers()
  vi.resetAllMocks()
})

const paziente: Paziente = {
  id: 'p1', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
  telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null,
  statoAccount: 'MAI_INVITATO', archiviato: false, obiettivoUltimaVisita: null, dataUltimaVisita: null,
  pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: '2026-12-28T11:00:00',
}

function visita(dataVisita: string, pesoKg: number, grasso: number | null = null, obiettivo: Visita['obiettivo'] = 'MANTENIMENTO'): Visita {
  return {
    id: dataVisita + pesoKg, dataVisita, altezzaCm: 178, pesoKg, bmi: pesoKg / 1.78 ** 2, whr: null, whtr: null, mamcCm: null,
    circonferenze: {
      vitaCm: null, fianchiCm: null, addomeCm: null, braccioRilassatoCm: null, cosciaCm: null, polpaccioCm: null, toraceCm: null,
      braccioContrattoCm: null, braccioRilassatoDominanteCm: null, braccioContrattoDominanteCm: null, cosciaDominanteCm: null, polpaccioDominanteCm: null,
    },
    parteDominante: null, note: null, obiettivo,
    plicometria: grasso === null ? null : {
      protocollo: 'JACKSON_POLLOCK_3', etniaAtleta: null,
      plicaPettoraleMm: null, plicaAscellareMm: null, plicaTricipitaleMm: null, plicaBicipitaleMm: null,
      plicaSottoscapolareMm: null, plicaSoprailiacaMm: null, plicaAddominaleMm: null, plicaCosciaMm: null, plicaPolpaccioMm: null,
      percentualeGrassoCorporeo: grasso, massaGrassaKg: (pesoKg * grasso) / 100, massaMagraKg: pesoKg * (1 - grasso / 100), fmi: 4.4, ffmi: 20.1,
    },
    bia: null, tdee: null,
  }
}
const DUE_VISITE = [visita('2026-11-01', 80, 20), visita('2026-12-01', 78, 18)]

async function monta(visite: Visita[], props: Partial<InstanceType<typeof PercorsoPaziente>['$props']> = {}) {
  const w = mount(PercorsoPaziente, {
    props: { paziente, visite, andamento: prepareAndamento(visite), caricamento: false, conCurva: true, ...props },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
  await flushPromises()
  return w
}
type Montato = Awaited<ReturnType<typeof monta>>

const indicatore = (w: Montato, id: string) => w.get(`[data-test="indicatore-${id}"]`)
const cliccabile = (w: Montato, id: string) => indicatore(w, id).element.tagName === 'BUTTON'
const curva = (w: Montato) => w.findComponent(PercorsoCurva)

describe('PercorsoPaziente', () => {
  it('parte dal peso e un clic su un indicatore cambia la misura della curva', async () => {
    const w = await monta(DUE_VISITE)
    expect(curva(w).props('nome')).toBe('Peso')
    expect(indicatore(w, 'peso').attributes('aria-pressed')).toBe('true')

    await indicatore(w, 'percentualeGrassoCorporeo').trigger('click')

    expect(curva(w).props('nome')).toBe('Massa grassa')
    expect(curva(w).props('andamento').ultimo).toBe(18)
    expect(indicatore(w, 'percentualeGrassoCorporeo').attributes('aria-pressed')).toBe('true')
    expect(indicatore(w, 'peso').attributes('aria-pressed')).toBe('false')
  })

  it('fuori dalla Panoramica restano i numeri, senza curva né pulsanti', async () => {
    const w = await monta(DUE_VISITE, { conCurva: false })
    expect(indicatore(w, 'peso').text()).toContain('78,00 kg')
    expect(cliccabile(w, 'peso')).toBe(false)
    expect(curva(w).exists()).toBe(false)
  })

  it('una misura presa una volta sola lo dice e non è cliccabile', async () => {
    const w = await monta([visita('2026-11-01', 80), visita('2026-12-01', 78, 18)])
    expect(cliccabile(w, 'peso')).toBe(true)
    expect(cliccabile(w, 'massaMagra')).toBe(false)
    expect(indicatore(w, 'massaMagra').text()).toContain('Una sola misurazione')
  })

  it('niente curva con una visita sola o con visite tutte dello stesso giorno', async () => {
    expect(curva(await monta([visita('2026-12-01', 78)])).exists()).toBe(false)
    expect(curva(await monta([visita('2026-12-01', 80), visita('2026-12-01', 78)])).exists()).toBe(false)
  })

  it('senza visite mostra un trattino per peso e BMI e toglie le misure di composizione', async () => {
    const w = await monta([])
    expect(indicatore(w, 'peso').text()).toContain('—')
    expect(indicatore(w, 'bmi').text()).toContain('—')
    expect(w.find('[data-test="indicatore-massaMagra"]').exists()).toBe(false)
  })

  it('la variazione ha la targhetta verde o rossa secondo l\'obiettivo, nessuna se è indifferente', async () => {
    const conObiettivo = async (obiettivo: Visita['obiettivo']) => {
      const w = await monta([visita('2026-11-01', 80), visita('2026-12-01', 78, null, obiettivo)])
      return indicatore(w, 'peso').findAll('span').find((s) => s.text().includes('vs prec.'))!.classes()
    }
    expect(await conObiettivo('DIMAGRIMENTO')).toContain('text-(--green-d)')
    expect(await conObiettivo('AUMENTO_PESO')).toContain('text-(--danger)')
    expect(await conObiettivo('MANTENIMENTO')).not.toContain('rounded-full')
  })

  it('chiede i piani del paziente senza le bozze e li passa alla curva', async () => {
    const piano = { id: 'a', nome: 'Fase 1', stato: 'ATTIVO', dataInizio: '2026-11-01', dataFine: null } as pianiApi.PianoAlimentareRigaLista
    vi.mocked(pianiApi.cerca).mockResolvedValue({ contenuto: [piano], paginaCorrente: 0, dimensionePagina: 20, totaleElementi: 1, totalePagine: 1 })
    const w = await monta(DUE_VISITE)
    expect(pianiApi.cerca).toHaveBeenCalledWith(expect.objectContaining({ pazienteId: 'p1', escludiBozze: true }))
    expect(curva(w).props('piani')).toEqual([piano])
  })

  it('se i piani non si caricano la curva resta', async () => {
    vi.mocked(pianiApi.cerca).mockRejectedValue(new Error('rete'))
    const w = await monta(DUE_VISITE)
    expect(curva(w).exists()).toBe(true)
    expect(curva(w).props('piani')).toEqual([])
  })

  it('passa la prossima visita, tranne che per un paziente archiviato', async () => {
    expect(curva(await monta(DUE_VISITE)).props('prossimaVisita')).toBe('2026-12-28')
    const archiviato = await monta(DUE_VISITE, { paziente: { ...paziente, archiviato: true } })
    expect(curva(archiviato).props('prossimaVisita')).toBeNull()
  })
})
