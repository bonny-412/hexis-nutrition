import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { dimentica, leggi, salva } from './dispositiviRicordati'

describe('dispositiviRicordati', () => {
  beforeEach(() => localStorage.clear())
  afterEach(() => vi.restoreAllMocks())

  // Test 18: la chiave è l'email normalizzata (maiuscole e spazi non contano).
  it('legge il token con l\'email normalizzata e tiene separati gli account', () => {
    salva('a@x.it', 't1')
    salva('b@x.it', 't2')

    expect(leggi('A@x.it ')).toBe('t1')
    expect(leggi(' b@X.it')).toBe('t2')
    expect(leggi('c@x.it')).toBeNull()
  })

  it('dimentica toglie solo il dispositivo di quell\'email', () => {
    salva('a@x.it', 't1')
    salva('b@x.it', 't2')

    dimentica('A@x.it')

    expect(leggi('a@x.it')).toBeNull()
    expect(leggi('b@x.it')).toBe('t2')
  })

  it('ignora un contenuto illeggibile in localStorage', () => {
    localStorage.setItem('hexis-dispositivi', '{non json')

    expect(leggi('a@x.it')).toBeNull()
    salva('a@x.it', 't1')
    expect(leggi('a@x.it')).toBe('t1')
  })

  it('salva e dimentica non lanciano se lo storage è pieno o bloccato', () => {
    salva('a@x.it', 't1')
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new DOMException('piena', 'QuotaExceededError') })

    expect(() => salva('b@x.it', 't2')).not.toThrow()
    expect(() => dimentica('a@x.it')).not.toThrow()
  })

  it('leggi restituisce solo una stringa', () => {
    localStorage.setItem('hexis-dispositivi', JSON.stringify({ 'a@x.it': 42, 'b@x.it': { x: 1 } }))

    expect(leggi('a@x.it')).toBeNull()
    expect(leggi('b@x.it')).toBeNull()
  })
})
