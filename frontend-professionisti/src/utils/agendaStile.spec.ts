import { describe, expect, it } from 'vitest'
import { Lock, StickyNote, Video } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { eventiDelGiorno } from './blocchi'
import { aspettoEvento, classiAspetto, conSpunta, contaImpegni, daConcludere, etichettaEvento, iconaTipo, primoDaAprire, veste, type Momento } from './agendaStile'

const OGGI = '2026-12-21'
const DOMANI = '2026-12-22'
const adesso: Momento = { oggi: OGGI, minuti: 11 * 60 }

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: OGGI, oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Anna', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
function promemoria(parziale: Partial<Appuntamento> = {}) {
  return impegno({ tipo: 'PROMEMORIA', stato: null, oraInizio: null, durataMinuti: null, testo: 'Laboratorio', ...parziale })
}
function blocco(parziale: Partial<Appuntamento> = {}) {
  return impegno({
    tipo: 'BLOCCO', stato: null, oraInizio: '09:00', durataMinuti: null, dataFine: OGGI, oraFine: '10:00',
    pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: 'Dentista', ...parziale,
  })
}
const prima = impegno({})

describe('aspettoEvento', () => {
  it.each<[string, Appuntamento, string]>([
    ['visita già finita', prima, 'passato'],
    ['visita in corso', impegno({ oraInizio: '10:30' }), 'studio'],
    ['videoconsulto futuro', impegno({ tipo: 'VIDEOCONSULTO', oraInizio: '15:00' }), 'video'],
    ['visita che finisce proprio adesso', impegno({ oraInizio: '10:00' }), 'passato'],
    ['visita conclusa di domani', impegno({ stato: 'CONCLUSA', data: DOMANI }), 'passato'],
    ['visita annullata', impegno({ stato: 'ANNULLATA' }), 'annullato'],
    ['promemoria fatto', promemoria({ fatto: true, data: DOMANI }), 'passato'],
    ['promemoria senza orario di oggi non fatto', promemoria(), 'promemoria'],
    ['promemoria senza orario di ieri', promemoria({ data: '2026-12-20' }), 'passato'],
    ['indisponibilità finita alle 10:00', blocco(), 'passato'],
    ['indisponibilità fino a domani', blocco({ data: '2026-12-20', dataFine: DOMANI }), 'chiusura'],
    ['giornata intera che finisce oggi', blocco({ giornataIntera: true, oraInizio: null, oraFine: null }), 'chiusura'],
    ['giornata intera finita ieri', blocco({ data: '2026-12-20', dataFine: '2026-12-20', giornataIntera: true, oraInizio: null, oraFine: null }), 'passato'],
    ['promemoria con orario non fatto, prima dell\'ora', promemoria({ oraInizio: '15:00' }), 'promemoria'],
    ['promemoria con orario non fatto, dopo l\'ora', promemoria({ oraInizio: '09:00' }), 'passato'],
  ])('%s', (_caso, a, atteso) => {
    expect(aspettoEvento(a, adesso)).toBe(atteso)
  })

  it('un impegno che scavalca la mezzanotte non è passato prima di finire', () => {
    const notturno = impegno({ oraInizio: '23:30', durataMinuti: 60 })
    expect(aspettoEvento(notturno, { oggi: OGGI, minuti: 30 })).toBe('studio')
    expect(aspettoEvento(notturno, { oggi: OGGI, minuti: 23 * 60 + 45 })).toBe('studio')
    expect(aspettoEvento(notturno, { oggi: DOMANI, minuti: 0 })).toBe('studio')
    expect(aspettoEvento(notturno, { oggi: DOMANI, minuti: 29 })).toBe('studio')
    expect(aspettoEvento(notturno, { oggi: DOMANI, minuti: 30 })).toBe('passato')
    expect(aspettoEvento(notturno, { oggi: '2026-12-23', minuti: 0 })).toBe('passato')
  })
})

describe('classiAspetto', () => {
  it('usa i token del tipo', () => {
    for (const aspetto of ['studio', 'video', 'promemoria', 'chiusura', 'passato'] as const) {
      expect(classiAspetto(aspetto)).toBe(`bg-(--ev-${aspetto}) text-(--ev-${aspetto}-fg)`)
    }
  })

  it('l\'annullato è solo contorno, con il testo barrato', () => {
    expect(classiAspetto('annullato')).toBe('border border-(--bd2) text-(--fg3) line-through')
  })
})

describe('daConcludere', () => {
  it('vale solo per una visita programmata già finita', () => {
    expect(daConcludere(prima, adesso)).toBe(true)
    expect(daConcludere(impegno({ oraInizio: '10:30' }), adesso)).toBe(false)
    expect(daConcludere(impegno({ stato: 'CONCLUSA' }), adesso)).toBe(false)
    expect(daConcludere(impegno({ stato: 'ANNULLATA' }), adesso)).toBe(false)
    expect(daConcludere(promemoria({ data: '2026-12-20' }), adesso)).toBe(false)
    expect(daConcludere(blocco(), adesso)).toBe(false)
  })
})

describe('conSpunta', () => {
  it('segna la visita conclusa e il promemoria fatto, non ciò che è solo passato', () => {
    expect(conSpunta(impegno({ stato: 'CONCLUSA' }))).toBe(true)
    expect(conSpunta(promemoria({ fatto: true }))).toBe(true)
    expect(conSpunta(prima)).toBe(false)
    expect(conSpunta(promemoria())).toBe(false)
    expect(conSpunta(blocco())).toBe(false)
  })
})

describe('veste', () => {
  it('raccoglie colore, segni ed etichetta; l’annullato ha il fondo del riquadro', () => {
    expect(veste(impegno({ tipo: 'VIDEOCONSULTO', stato: 'CONCLUSA' }), adesso)).toMatchObject({ spunta: true, icona: Video })
    const annullato = veste(impegno({ stato: 'ANNULLATA' }), adesso)
    expect(annullato.classi).toContain('bg-(--surf)')
    expect(annullato.etichetta).toBe('Visita in studio, Anna Ferri, 09:00–10:00, annullata')
  })
})

describe('iconaTipo', () => {
  it('distingue i tipi oltre al colore; la visita in studio non ha icona', () => {
    expect(iconaTipo(prima)).toBeNull()
    expect(iconaTipo(impegno({ tipo: 'VIDEOCONSULTO' }))).toBe(Video)
    expect(iconaTipo(promemoria())).toBe(StickyNote)
    expect(iconaTipo(blocco())).toBe(Lock)
  })
})

describe('etichettaEvento', () => {
  it('dice tipo, nome, orario e stato', () => {
    expect(etichettaEvento(prima, adesso)).toBe('Visita in studio, Anna Ferri, 09:00–10:00, da concludere')
    expect(etichettaEvento(impegno({ tipo: 'VIDEOCONSULTO', stato: 'CONCLUSA' }), adesso))
      .toBe('Videoconsulto, Anna Ferri, 09:00–10:00, conclusa')
    expect(etichettaEvento(impegno({ stato: 'ANNULLATA', oraInizio: '15:00' }), adesso))
      .toBe('Visita in studio, Anna Ferri, 15:00–16:00, annullata')
  })

  it('per i promemoria, anche senza orario', () => {
    expect(etichettaEvento(promemoria(), adesso)).toBe('Promemoria, Laboratorio')
    expect(etichettaEvento(promemoria({ oraInizio: '15:00', fatto: true }), adesso)).toBe('Promemoria, Laboratorio, 15:00, fatto')
  })

  it('per le indisponibilità, intere o su più giorni, senza ripetere il nome', () => {
    expect(etichettaEvento(blocco({ testo: null }), adesso)).toBe('Indisponibilità, 09:00–10:00')
    expect(etichettaEvento(blocco({ giornataIntera: true, oraInizio: null, oraFine: null }), adesso))
      .toBe('Indisponibilità, Dentista, Tutto il giorno')
    expect(etichettaEvento(blocco({ dataFine: '2026-12-23', giornataIntera: true, oraInizio: null, oraFine: null }), adesso))
      .toBe('Indisponibilità, Dentista, dal 21 dic al 23 dic')
    expect(etichettaEvento(blocco({ dataFine: '2026-12-23' }), adesso))
      .toBe('Indisponibilità, Dentista, 21 dic 09:00–23 dic 10:00')
  })

  it('per un\'indisponibilità proiettata su un giorno, l\'orario di quel giorno', () => {
    const [primoGiorno] = eventiDelGiorno([blocco({ dataFine: '2026-12-23' })], OGGI)
    expect(etichettaEvento(primoGiorno, adesso)).toBe('Indisponibilità, Dentista, 09:00–20:00')
  })
})

describe('contaImpegni', () => {
  const annullata = impegno({ stato: 'ANNULLATA' })
  it.each<[string, Appuntamento[]]>([
    ['2 visite', [prima, impegno({ tipo: 'VIDEOCONSULTO' })]],
    ['2 impegni', [prima, promemoria()]],
    ['1 visita', [prima, annullata]],
    ['1 impegno', [promemoria(), annullata]],
    ['2 visite', [annullata, annullata]],
  ])('%s', (atteso, eventi) => {
    expect(contaImpegni(eventi)).toBe(atteso)
  })
})

describe('primoDaAprire', () => {
  const annullata = impegno({ id: 'annullata', stato: 'ANNULLATA' })
  const conclusa = impegno({ id: 'conclusa', stato: 'CONCLUSA' })
  const daChiudere = impegno({ id: 'da-chiudere' })
  const futura = impegno({ id: 'futura', oraInizio: '15:00' })
  it.each<[string, Appuntamento[]]>([
    ['futura', [annullata, daChiudere, futura]],
    ['da-chiudere', [annullata, conclusa, daChiudere]],
    ['annullata', [annullata, conclusa]],
  ])('%s', (atteso, eventi) => {
    expect(primoDaAprire(eventi, adesso)?.id).toBe(atteso)
  })
})
