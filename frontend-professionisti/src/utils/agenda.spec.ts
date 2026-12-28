import { describe, expect, it } from 'vitest'
import { gruppiConNomiCoperti, lineaAdesso, minutoDaPosizione, oraCoperta, oraDaMinuti, posizioneEvento, raggruppaSovrapposti, ritagliaInGriglia, scorrimentoIniziale, stileAffiancato, stileCorsia } from './agenda'

describe('oraDaMinuti', () => {
  it('scrive ore e minuti su due cifre', () => {
    expect([oraDaMinuti(0), oraDaMinuti(545), oraDaMinuti(1200)]).toEqual(['00:00', '09:05', '20:00'])
  })
})

describe('oraCoperta', () => {
  it('nasconde solo l\'ora intera su cui cade l\'etichetta di adesso', () => {
    const alle = (minuti: number) => [8, 9].map((h) => oraCoperta(h, lineaAdesso(minuti)))
    expect(alle(8 * 60 + 15)).toEqual([true, false])
    expect(alle(8 * 60 + 40)).toEqual([false, false])
    expect(alle(8 * 60 + 55)).toEqual([false, true])
    expect(oraCoperta(8, null)).toBe(false)
  })
})

describe('raggruppaSovrapposti', () => {
  it('unisce chi si tocca anche solo per catena; chi è attaccato resta a parte', () => {
    const e = (inizioMin: number, fineMin: number) => ({ inizioMin, fineMin })
    expect(raggruppaSovrapposti([e(600, 630), e(540, 600), e(570, 615), e(700, 730), e(730, 760)]))
      .toEqual([[e(540, 600), e(570, 615), e(600, 630)], [e(700, 730)], [e(730, 760)]])
  })
})

describe('ritagliaInGriglia', () => {
  it.each([
    ['09:00', 60, 540, 600],
    ['06:30', 60, 420, 450],
    ['19:30', 60, 1170, 1200],
    ['21:00', 60, 1185, 1200],
    ['10:00', null, 600, 630],
  ])('%s per %s minuti sta tra %i e %i', (ora, durata, inizioMin, fineMin) => {
    expect(ritagliaInGriglia(ora, durata)).toMatchObject({ inizioMin, fineMin })
  })

  it('dà anche la posizione in pixel', () => {
    expect(ritagliaInGriglia('08:00', 30)).toMatchObject({ topPx: 64, altezzaPx: 32 })
  })
})

describe('linea e scorrimento dell’ora corrente', () => {
  it('la linea c’è solo dentro le 07:00–20:00', () => {
    expect(lineaAdesso(630)).toEqual({ ora: '10:30', top: 224 })
    expect(lineaAdesso(419)).toBeNull()
    expect(lineaAdesso(1200)).toBeNull()
  })

  it('lo scorrimento parte un’ora prima di adesso, o dalle 08:00', () => {
    expect([scorrimentoIniziale(630), scorrimentoIniziale(null), scorrimentoIniziale(400)]).toEqual([160, 64, 0])
  })
})

describe('minutoDaPosizione', () => {
  it.each([
    [0, 420],
    [63, 450],
    [64, 480],
    [5000, 1170],
    [-5, 420],
  ])('a %i px dall’alto della griglia corrisponde il minuto %i', (offset, minuto) => {
    expect(minutoDaPosizione(offset)).toBe(minuto)
  })

  it('usa la stessa scala degli eventi: 64 px per ora', () => {
    expect(posizioneEvento('08:00', 60)).toEqual({ topPx: 64, altezzaPx: 64 })
  })
})

describe('stileAffiancato', () => {
  it('divide in parti uguali fino a tre corsie', () => {
    expect(stileAffiancato(0, 1)).toEqual({ left: '0%', width: '100%', zIndex: 1 })
    expect(stileAffiancato(1, 2)).toEqual({ left: '50%', width: '50%', zIndex: 2 })
  })

  it('da quattro corsie usa la cascata', () => {
    expect(stileAffiancato(3, 4)).toEqual(stileCorsia(3, 4))
  })
})

describe('gruppiConNomiCoperti', () => {
  const e = (inizioMin: number, fineMin: number, annullato = false) => ({ inizioMin, fineMin, annullato })
  const gruppi = (...eventi: ReturnType<typeof e>[]) => gruppiConNomiCoperti(eventi, (x) => !x.annullato)

  it('raggruppa chi inizia prima che finisca la riga del nome dell\'altro (15 minuti)', () => {
    expect(gruppi(e(540, 600), e(554, 600))).toHaveLength(1)
    expect(gruppi(e(540, 600), e(555, 600))).toEqual([])
    expect(gruppi(e(540, 600), e(600, 660))).toEqual([])
  })

  it('il nome di un annullato può restare coperto', () => {
    expect(gruppi(e(540, 600, true), e(540, 600))).toEqual([])
    expect(gruppi(e(540, 600), e(540, 600, true))).toHaveLength(1)
  })

  it('basta un nome coperto perché tutto il gruppo diventi un blocco; gli altri gruppi no', () => {
    const [a, b, c, d] = [e(540, 600), e(540, 600), e(580, 640), e(700, 760)]
    expect(gruppi(a, b, c, d)).toEqual([[a, b, c]])
  })
})
