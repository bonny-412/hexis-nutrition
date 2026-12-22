import { describe, expect, it } from 'vitest'
import { ETICHETTE_OBIETTIVO, categoriaBmi, formattaNumero, haCirconferenze } from './visita'
import type { Visita } from '@/api/pazienti'

describe('ETICHETTE_OBIETTIVO', () => {
  it('associa un\'etichetta leggibile a ogni valore di obiettivo', () => {
    expect(ETICHETTE_OBIETTIVO.DIMAGRIMENTO).toBe('Dimagrimento')
    expect(ETICHETTE_OBIETTIVO.AUMENTO_PESO).toBe('Aumento peso')
    expect(ETICHETTE_OBIETTIVO.IPERTROFIA).toBe('Ipertrofia')
    expect(ETICHETTE_OBIETTIVO.RICOMPOSIZIONE).toBe('Ricomposizione')
    expect(ETICHETTE_OBIETTIVO.MANTENIMENTO).toBe('Mantenimento')
    expect(ETICHETTE_OBIETTIVO.EDUCATIVO).toBe('Educativo')
    expect(ETICHETTE_OBIETTIVO.PREPARAZIONE_SPORTIVA).toBe('Preparazione sportiva')
  })
})

describe('categoriaBmi', () => {
  it('restituisce null se il bmi non è disponibile', () => {
    expect(categoriaBmi(null)).toBeNull()
  })

  it('classifica correttamente le fasce OMS', () => {
    expect(categoriaBmi(17)).toBe('Sottopeso lieve')
    expect(categoriaBmi(22)).toBe('Normopeso')
    expect(categoriaBmi(27)).toBe('Sovrappeso (pre-obesità)')
    expect(categoriaBmi(32)).toBe('Obesità classe I')
  })

  it('tratta i valori di confine come appartenenti alla fascia superiore', () => {
    expect(categoriaBmi(18.5)).toBe('Normopeso')
    expect(categoriaBmi(25)).toBe('Sovrappeso (pre-obesità)')
    expect(categoriaBmi(30)).toBe('Obesità classe I')
  })
})

describe('formattaNumero', () => {
  it('formatta con la notazione italiana e due cifre decimali di default', () => {
    expect(formattaNumero(77.5)).toBe('77,50')
    expect(formattaNumero(80)).toBe('80,00')
  })

  it('rispetta il numero di decimali richiesto', () => {
    expect(formattaNumero(18.25, 2)).toBe('18,25')
    expect(formattaNumero(80, 0)).toBe('80')
  })
})

describe('haCirconferenze', () => {
  const conCirconferenze = (circonferenze: Record<string, unknown>) => ({ circonferenze }) as unknown as Visita

  it('è falso senza visita o con tutte le misure vuote', () => {
    expect(haCirconferenze(null)).toBe(false)
    expect(haCirconferenze(undefined)).toBe(false)
    expect(haCirconferenze(conCirconferenze({ vitaCm: null, cosciaCm: null }))).toBe(false)
  })

  it('è vero con almeno una misura, del tronco o degli arti', () => {
    expect(haCirconferenze(conCirconferenze({ vitaCm: 80 }))).toBe(true)
    expect(haCirconferenze(conCirconferenze({ vitaCm: null, polpaccioDominanteCm: 36 }))).toBe(true)
  })

  it('ignora i campi che la card non mostra e quelli assenti', () => {
    expect(haCirconferenze(conCirconferenze({ id: 'c1' }))).toBe(false)
  })
})
