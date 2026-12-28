import { describe, expect, it } from 'vitest'
import {
  bloccaTastoNonIntero, erroreConfermaPassword, erroreNuovaPassword, erroreDataFinePiano, erroreDataInizioPiano, erroreGrammiPorzione, erroreKcal, erroreObiettivoKcal,
  filtraKcal, kcalPerCampo,
} from './validators'

// Regressioni del collaudo del 27/11/2026, gruppo 5.
describe('validatori del piano', () => {
  it('bug 10: un obiettivo di 0 kcal non è valido', () => {
    expect(erroreObiettivoKcal('0')).toBe("L'obiettivo deve essere maggiore di 0 kcal.")
    expect(erroreObiettivoKcal('0,0')).toBe("L'obiettivo deve essere maggiore di 0 kcal.")
    expect(erroreObiettivoKcal('')).toBe('Il valore è obbligatorio.')
    expect(erroreObiettivoKcal('2331')).toBeUndefined()
  })

  it('bug 08: una data scritta ma inesistente è "non valida", non "obbligatoria"', () => {
    expect(erroreDataFinePiano('', '2027-01-01', true)).toBe('La data di fine non è valida.')
    expect(erroreDataFinePiano('', '2027-01-01')).toBe('La data di fine è obbligatoria.')
    expect(erroreDataInizioPiano('', true)).toBe('La data di partenza non è valida.')
  })

  it('bug 06: un meno incollato nei grammi è un errore, non una porzione positiva', () => {
    expect(erroreGrammiPorzione('10', true)).toBe('La quantità non può essere negativa.')
    expect(erroreGrammiPorzione('10')).toBeUndefined()
  })

  it('bug 07: una porzione da 0 g o vuota non è valida', () => {
    expect(erroreGrammiPorzione('0')).toBe('La quantità deve essere maggiore di 0 g.')
    expect(erroreGrammiPorzione('0,0')).toBe('La quantità deve essere maggiore di 0 g.')
    expect(erroreGrammiPorzione('')).toBe('Inserisci la quantità.')
    expect(erroreGrammiPorzione('62,5')).toBeUndefined()
  })
})

describe('kcal intere', () => {
  it('un valore incollato con i decimali perde i decimali, non unisce le cifre', () => {
    expect(filtraKcal('350,5')).toBe('350')
    expect(filtraKcal('2287.66')).toBe('2287')
    expect(filtraKcal('2.287')).toBe('2287')
    expect(filtraKcal('2.287,66')).toBe('2287')
    expect(filtraKcal('12345')).toBe('1234')
    expect(filtraKcal('abc')).toBe('')
  })

  it('i valori salvati con i decimali si arrotondano nel campo', () => {
    expect(kcalPerCampo(2287.66)).toBe('2288')
    expect(kcalPerCampo(0)).toBe('0')
    expect(kcalPerCampo(null)).toBe('')
  })

  it('un decimale non è valido', () => {
    expect(erroreKcal('350,5')).toBe('Inserisci un numero intero (es. 350).')
    expect(erroreObiettivoKcal('2287,66')).toBe('Inserisci un numero intero (es. 350).')
    expect(erroreKcal('0')).toBeUndefined()
  })

  it('virgola e punto non si possono digitare, le cifre e le scorciatoie sì', () => {
    const premi = (key: string, extra = {}) => {
      const evento = new KeyboardEvent('keydown', { key, cancelable: true, ...extra })
      bloccaTastoNonIntero(evento)
      return evento.defaultPrevented
    }
    expect([premi(','), premi('.'), premi('a')]).toEqual([true, true, true])
    expect([premi('5'), premi('Backspace'), premi('v', { ctrlKey: true })]).toEqual([false, false, false])
  })
})

describe('nuova password', () => {
  it('va da 8 a 72 caratteri e non può essere di soli spazi', () => {
    expect(erroreNuovaPassword('')).toBe('La nuova password è obbligatoria.')
    expect(erroreNuovaPassword(' '.repeat(10))).toBe('La nuova password è obbligatoria.')
    expect(erroreNuovaPassword('a'.repeat(7))).toBe('La password deve avere almeno 8 caratteri.')
    expect(erroreNuovaPassword('a'.repeat(73))).toBe('La password può avere al massimo 72 caratteri.')
    expect([erroreNuovaPassword('a'.repeat(8)), erroreNuovaPassword('a'.repeat(72))]).toEqual([undefined, undefined])
  })

  it('la conferma è obbligatoria e deve essere uguale', () => {
    expect(erroreConfermaPassword('', 'nuova1234')).toBe('Ripeti la nuova password.')
    expect(erroreConfermaPassword('nuova123', 'nuova1234')).toBe('Le due password non coincidono.')
    expect(erroreConfermaPassword('nuova1234', 'nuova1234')).toBeUndefined()
  })
})
