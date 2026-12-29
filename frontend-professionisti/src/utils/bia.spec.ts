import { describe, expect, it } from 'vitest'
import type { Bia, Plicometria, Visita } from '@/api/pazienti'
import { massaGrassaPrincipale, puntiDaMostrare, puntiRxc, scalaRxc, tacche, valoriBia, type PuntoRxc } from './bia'

function bia(altro: Partial<Bia> = {}): Bia {
  return {
    origine: 'CSV', dataEsame: '2026-12-14', pesoEsameKg: 80, altezzaEsameCm: 178, rzOhm: 452, xcOhm: 55, angoloFase: 6.9,
    massaGrassaKg: 16, massaMagraKg: 64, massaMuscoloScheletricaKg: null, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7,
    metabolismoBasaleKcal: 1740, tessutoMagroBracciaKg: null, tessutoMagroGambeKg: null, idratazionePerc: null, indiceNutrizionale: null,
    ...altro,
  }
}
const visita = (altro: Partial<Visita> = {}) => ({ id: 'v1', dataVisita: '2026-12-14', altezzaCm: 170, pesoKg: 100, plicometria: null, bia: bia(), ...altro }) as Visita
const punto = (i: number): PuntoRxc => ({ visitaId: `v${i}`, data: `2026-01-${String(i).padStart(2, '0')}`, rh: 250 + i, xh: 30 })
const valore = (v: Visita, chiave: string) => valoriBia(v).find((x) => x.chiave === chiave)

describe('punti del grafico', () => {
  it('divide resistenza e reattanza per l’altezza dell’esame', () => {
    const [p] = puntiRxc([visita()])
    expect(p!.rh).toBeCloseTo(253.9, 1)
    expect(p!.xh).toBeCloseTo(30.9, 1)
  })
  it('senza altezza dell’esame usa quella della visita e salta le visite senza BIA', () => {
    const punti = puntiRxc([visita({ id: 'v0', bia: null }), visita({ altezzaCm: 200, bia: bia({ altezzaEsameCm: null }) })])
    expect(punti.map((p) => [p.visitaId, p.rh])).toEqual([['v1', 226]])
  })
  it('mostra gli ultimi 8 fino alla visita aperta', () => {
    const dieci = Array.from({ length: 10 }, (_, i) => punto(i + 1))
    expect(puntiDaMostrare(dieci).map((p) => p.visitaId)).toEqual(dieci.slice(2).map((p) => p.visitaId))
    expect(puntiDaMostrare(dieci, 'v9').map((p) => p.visitaId)).toEqual(dieci.slice(1, 9).map((p) => p.visitaId))
    expect(puntiDaMostrare(dieci, 'v2')).toHaveLength(2)
  })
})

describe('scala del grafico', () => {
  it('un punto solo sta al centro di una scala larga 100 e alta 10', () => {
    expect(scalaRxc([{ ...punto(1), rh: 250, xh: 30 }])).toEqual({ x: [200, 300], y: [25, 35] })
  })
  it('contiene tutti i punti con un margine per lato, dove stanno le date', () => {
    const { x, y } = scalaRxc([{ ...punto(1), rh: 200, xh: 20 }, { ...punto(2), rh: 400, xh: 40 }])
    expect(x).toEqual([165, 435])
    expect(y).toEqual([16.5, 43.5])
  })
  it('non scende sotto zero e resta larga uguale', () => {
    expect(scalaRxc([{ ...punto(1), rh: 20, xh: 2 }])).toEqual({ x: [0, 100], y: [0, 10] })
  })
  it('mette le tacche su numeri tondi dentro la scala', () => {
    expect(tacche([203.9, 303.9])).toEqual([220, 240, 260, 280, 300])
    expect(tacche([25.9, 35.9])).toEqual([26, 28, 30, 32, 34])
  })
})

describe('valori della BIA', () => {
  it('calcola l’acqua intracellulare e le percentuali su ciò a cui si riferiscono', () => {
    expect(valore(visita(), 'acquaIntracellulare')).toMatchObject({ valore: '29,0 L', perc: '60,8% dell’acqua totale' })
    expect(valore(visita(), 'massaGrassaKg')).toMatchObject({ valore: '16,0 kg', perc: '20,0% del peso' })
    expect(valore(visita(), 'angoloFase')).toMatchObject({ valore: '6,9°', perc: null })
  })
  it('senza peso dell’esame usa quello della visita', () => {
    expect(valore(visita({ bia: bia({ pesoEsameKg: null }) }), 'massaGrassaKg')!.perc).toBe('16,0% del peso')
  })
  it('lascia fuori quello che manca', () => {
    const chiavi = valoriBia(visita({ bia: bia({ acquaTotaleL: null }) })).map((v) => v.chiave)
    expect(chiavi).not.toContain('acquaTotaleL')
    expect(chiavi).not.toContain('acquaIntracellulare')
    expect(chiavi).not.toContain('massaMuscoloScheletricaKg')
    expect(valore(visita({ bia: bia({ acquaTotaleL: null }) }), 'acquaExtracellulareL')!.perc).toBeNull()
    expect(valoriBia(visita({ bia: null }))).toEqual([])
  })
})

describe('massa grassa in evidenza', () => {
  it('viene dalla plicometria, e dalla BIA solo se la plicometria manca', () => {
    const plicometria = { percentualeGrassoCorporeo: 19.1 } as Plicometria
    expect(massaGrassaPrincipale(visita({ plicometria }))).toEqual({ perc: 19.1, origine: 'plicometria' })
    expect(massaGrassaPrincipale(visita())).toEqual({ perc: 20, origine: 'BIA' })
    expect(massaGrassaPrincipale(visita({ bia: null }))).toBeNull()
  })
  it('dalla BIA è arrotondata come si legge, così le differenze tornano con i numeri a schermo', () => {
    expect(massaGrassaPrincipale(visita({ bia: bia({ massaGrassaKg: 15.1, pesoEsameKg: 69.7 }) }))!.perc).toBe(21.7)
  })
})
