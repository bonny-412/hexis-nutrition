import { describe, expect, it } from 'vitest'
import type { Appuntamento } from '@/api/agenda'
import { giorniDellaSettimana } from './agenda'
import { fasceDellaSettimana } from './fasceAgenda'

const SETTIMANA = giorniDellaSettimana('2026-12-21')
const SETTIMANA_DOPO = giorniDellaSettimana('2026-12-28')

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-21', oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Anna', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
/** Indisponibilità a giornate intere da `data` a `dataFine`. */
function chiusura(data: string, dataFine: string, parziale: Partial<Appuntamento> = {}) {
  return impegno({
    id: `${data}/${dataFine}`, tipo: 'BLOCCO', stato: null, data, dataFine, oraInizio: null, durataMinuti: null,
    oraFine: null, giornataIntera: true, pazienteId: null, pazienteNome: null, pazienteCognome: null, ...parziale,
  })
}

/** Le fasce senza l'appuntamento, con solo il suo id. */
function fasce(appuntamenti: Appuntamento[], giorni = SETTIMANA) {
  return fasceDellaSettimana(appuntamenti, giorni).map(({ a, ...resto }) => ({ id: a.id, ...resto }))
}
function fascia(id: string, daIndice: number, aIndice: number, riga = 0, continuaPrima = false, continuaDopo = false) {
  return { id, daIndice, aIndice, riga, continuaPrima, continuaDopo }
}

describe('fasceDellaSettimana', () => {
  const natale = chiusura('2026-12-24', '2027-01-06')

  it('una chiusura dentro la settimana è una fascia sola', () => {
    expect(fasce([chiusura('2026-12-24', '2026-12-26')])).toEqual([fascia('2026-12-24/2026-12-26', 3, 5)])
  })

  it('una chiusura che finisce dopo la settimana prosegue a destra', () => {
    expect(fasce([natale])).toEqual([fascia(natale.id, 3, 6, 0, false, true)])
  })

  it('nella settimana dopo prosegue da entrambi i lati', () => {
    expect(fasce([natale], SETTIMANA_DOPO)).toEqual([fascia(natale.id, 0, 6, 0, true, true)])
  })

  it('due chiusure sovrapposte stanno su due righe', () => {
    expect(fasce([chiusura('2026-12-23', '2026-12-25'), chiusura('2026-12-22', '2026-12-23')])).toEqual([
      fascia('2026-12-22/2026-12-23', 1, 2, 0),
      fascia('2026-12-23/2026-12-25', 2, 4, 1),
    ])
  })

  it('due chiusure consecutive stanno sulla stessa riga', () => {
    expect(fasce([chiusura('2026-12-22', '2026-12-23'), chiusura('2026-12-24', '2026-12-25')])).toEqual([
      fascia('2026-12-22/2026-12-23', 1, 2),
      fascia('2026-12-24/2026-12-25', 3, 4),
    ])
  })

  it('le indisponibilità a orari e le visite non compaiono', () => {
    const aOrari = chiusura('2026-12-22', '2026-12-22', { giornataIntera: false, oraInizio: '09:00', oraFine: '12:00' })
    expect(fasce([aOrari, impegno({})])).toEqual([])
  })

  it('di un’indisponibilità che comincia e finisce a metà giornata copre solo i giorni interi', () => {
    const aMezzo = chiusura('2026-12-22', '2026-12-25', { giornataIntera: false, oraInizio: '14:00', oraFine: '10:00' })
    expect(fasce([aMezzo])).toEqual([fascia(aMezzo.id, 2, 3)])
  })

  it('il promemoria senza orario sta nel suo giorno, quello con orario no', () => {
    const promemoria = { tipo: 'PROMEMORIA', stato: null, data: '2026-12-23', durataMinuti: null } as const
    expect(
      fasce([
        impegno({ ...promemoria, id: 'senza', oraInizio: null }),
        impegno({ ...promemoria, id: 'con', oraInizio: '10:00' }),
        impegno({ ...promemoria, id: 'fuori', oraInizio: null, data: '2026-12-28' }),
      ]),
    ).toEqual([fascia('senza', 2, 2)])
  })

  it('vale per qualunque elenco di giorni consecutivi', () => {
    expect(fasce([natale], ['2026-12-23', '2026-12-24', '2026-12-25'])).toEqual([fascia(natale.id, 1, 2, 0, false, true)])
  })
})
