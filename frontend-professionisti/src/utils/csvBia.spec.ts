import { describe, expect, it } from 'vitest'
import { esameIniziale, incoerenze, leggiCsvBia, stessaPersona, type EsameBia } from './csvBia'

// Stessa struttura dei file di BodyGram, con persone e valori inventati.
const COLONNE = [
  'Group', 'Surname', 'Name', 'Gender', 'Height', 'ExamDate', 'ExamHour', 'Age', 'Weight', 'Rz', 'Xc', 'Configuration',
  'FFM', 'TBW', 'ECW', 'BCM', 'FM', 'PA', 'BMR', 'Hydration', 'SMM', 'aLST', 'lLST', 'BirthDate',
]
const ESAME: Record<string, string> = {
  Group: 'Prova', Surname: 'Rossi', Name: 'Mario', Gender: 'M', Height: '180', ExamDate: '01/03/26', ExamHour: '10:30:00', Age: '36',
  Weight: '80,2', Rz: '452,3', Xc: '55,1', Configuration: 'Sport & Activity', FFM: '65,7', TBW: '47,7', ECW: '18,7', BCM: '0',
  FM: '14,5', PA: '6,9', BMR: '1.910,4', Hydration: '0', SMM: '35,3', aLST: '9,5', lLST: '27,3', BirthDate: '1990-01-01',
}

function csv(esami: Array<Record<string, string>>, { colonne = COLONNE, separatore = ';', aCapo = '\n' } = {}): string {
  return [colonne.join(separatore), ...esami.map((e) => colonne.map((c) => ({ ...ESAME, ...e })[c]).join(separatore))].join(aCapo) + aCapo
}

function letto(testo: string) {
  const esito = leggiCsvBia(testo)
  if (esito.tipo !== 'letto') throw new Error(`atteso «letto», arrivato «${esito.tipo}»`)
  return esito
}

const COMPLETO = {
  dataEsame: '2026-03-01', pesoEsameKg: 80.2, altezzaEsameCm: 180, rzOhm: 452.3, xcOhm: 55.1, angoloFase: 6.9,
  massaGrassaKg: 14.5, massaMagraKg: 65.7, massaMuscoloScheletricaKg: 35.3, acquaTotaleL: 47.7, acquaExtracellulareL: 18.7,
  metabolismoBasaleKcal: 1910.4, tessutoMagroBracciaKg: 9.5, tessutoMagroGambeKg: 27.3, idratazionePerc: null, indiceNutrizionale: null,
}

describe('leggiCsvBia', () => {
  it('legge tutti i valori di un esame', () => {
    const esito = letto(csv([{}]))
    expect(esito.persona).toEqual({ nome: 'Mario', cognome: 'Rossi', dataNascita: '1990-01-01' })
    expect(esito.esami).toEqual([{ data: '2026-03-01', ora: '10:30', valori: COMPLETO, mancanti: [] }])
  })

  it('ordina gli esami dal più recente, contando anche l’ora', () => {
    const esami = letto(csv([
      { ExamDate: '05/02/26' }, { ExamDate: '01/03/26', ExamHour: '09:00:00' }, { ExamDate: '20/12/25' }, { ExamDate: '01/03/26', ExamHour: '15:00:00' },
    ])).esami
    expect(esami.map((e) => `${e.data} ${e.ora}`)).toEqual(['2026-03-01 15:00', '2026-03-01 09:00', '2026-02-05 10:30', '2025-12-20 10:30'])
  })

  it('trova le colonne per nome, non per posizione', () => {
    expect(letto(csv([{}], { colonne: [...COLONNE].reverse() })).esami[0].valori).toEqual(COMPLETO)
  })

  it('accetta BOM, a capo di Windows e celle tra virgolette', () => {
    const testo = '\uFEFF' + csv([{ Group: '"Squadra; prima"', Surname: '"Rossi"' }], { aCapo: '\r\n' })
    expect(letto(testo).persona.cognome).toBe('Rossi')
    expect(letto(testo).esami[0].valori).toEqual(COMPLETO)
  })

  it('uno zero è un valore non calcolato: resta vuoto e viene detto', () => {
    const esame = letto(csv([{ SMM: '0', PA: '' }])).esami[0]
    expect(esame.valori.massaMuscoloScheletricaKg).toBeNull()
    expect(esame.valori.angoloFase).toBeNull()
    expect(esame.mancanti).toEqual(['Angolo di fase', 'Massa muscolo-scheletrica'])
  })

  it.each([['1.5'], ['12,5 kg'], ['-3'], ['1,2,3'], ['12.34,5'], ['n.d.']])('non indovina un numero scritto come «%s»', (scritto) => {
    const esame = letto(csv([{ FM: scritto }])).esami[0]
    expect(esame.valori.massaGrassaKg).toBeNull()
    expect(esame.mancanti).toEqual(['Massa grassa'])
  })

  it('una colonna facoltativa assente equivale a un valore mancante', () => {
    const esame = letto(csv([{}], { colonne: COLONNE.filter((c) => c !== 'SMM') })).esami[0]
    expect(esame.mancanti).toEqual(['Massa muscolo-scheletrica'])
  })

  it('arrotonda ai decimali accettati dal server', () => {
    const { valori } = letto(csv([{ Weight: '80,256', FM: '14,55', Rz: '452,34' }])).esami[0]
    expect([valori.pesoEsameKg, valori.massaGrassaKg, valori.rzOhm]).toEqual([80.26, 14.6, 452.3])
  })

  it('scarta gli esami senza data valida, resistenza o reattanza', () => {
    const esami = letto(csv([{ ExamDate: '31/02/26' }, { ExamDate: '2026-03-01' }, { Rz: '0' }, { Xc: '' }, { ExamDate: '02/03/26' }])).esami
    expect(esami.map((e) => e.data)).toEqual(['2026-03-02'])
  })

  it('senza nessun esame utile lo dice', () => {
    expect(leggiCsvBia(csv([{ Rz: '0' }]))).toEqual({ tipo: 'senza-esami' })
    expect(leggiCsvBia(csv([]))).toEqual({ tipo: 'senza-esami' })
  })

  it('riconosce un file con più pazienti, anche se l’altro ha solo esami da scartare', () => {
    expect(leggiCsvBia(csv([{}, { Name: 'Anna' }]))).toEqual({ tipo: 'piu-pazienti' })
    expect(leggiCsvBia(csv([{}, { Surname: 'Verdi', Rz: '0' }]))).toEqual({ tipo: 'piu-pazienti' })
    expect(leggiCsvBia(csv([{}, { BirthDate: '1991-01-01' }]))).toEqual({ tipo: 'piu-pazienti' })
  })

  it('maiuscole e spazi in più non fanno due pazienti', () => {
    expect(letto(csv([{ Name: 'Mario ' }, { Name: 'MARIO', Surname: ' rossi', ExamDate: '02/03/26' }])).esami).toHaveLength(2)
  })

  it.each([
    ['vuoto', ''],
    ['un altro testo', '%PDF-1.4 qualcosa'],
    ['salvato con le virgole', csv([{}], { separatore: ',' })],
    ['senza una colonna necessaria', csv([{}], { colonne: COLONNE.filter((c) => c !== 'Xc') })],
    ['con una riga troncata', csv([{}]).trimEnd().slice(0, -30)],
    ['con virgolette mai chiuse', csv([{ Surname: '"Rossi' }])],
  ])('non riconosce un file %s', (_caso, testo) => {
    expect(leggiCsvBia(testo)).toEqual({ tipo: 'sconosciuto' })
  })
})

describe('esameIniziale', () => {
  const esami = [['2026-03-01', '15:00'], ['2026-03-01', '09:00'], ['2026-02-05', '10:00']]
    .map(([data, ora]) => ({ data, ora }) as EsameBia)

  it('sceglie l’ultimo esame del giorno della visita', () => {
    expect(esameIniziale(esami, '2026-02-05')).toBe(2)
    expect(esameIniziale(esami, '2026-03-01')).toBe(0)
  })

  it('senza un esame di quel giorno sceglie il più recente', () => {
    expect(esameIniziale(esami, '2026-02-20')).toBe(0)
    expect(esameIniziale(esami, '')).toBe(0)
  })
})

describe('incoerenze', () => {
  it('nessuna con valori coerenti o entro la tolleranza', () => {
    expect(incoerenze(COMPLETO)).toEqual([])
    expect(incoerenze({ ...COMPLETO, massaGrassaKg: 14.8 })).toEqual([])
  })

  it('massa grassa più magra diversa dal peso dell’esame', () => {
    expect(incoerenze({ ...COMPLETO, massaGrassaKg: 14.9 })).toEqual(['Massa grassa e massa magra insieme non danno il peso dell’esame.'])
  })

  it('angolo di fase che non corrisponde a resistenza e reattanza', () => {
    expect(incoerenze({ ...COMPLETO, angoloFase: 7.2 })).toEqual(['L’angolo di fase non corrisponde a resistenza e reattanza.'])
  })

  it('salta i controlli a cui manca un dato', () => {
    expect(incoerenze({ ...COMPLETO, pesoEsameKg: null, angoloFase: null, massaGrassaKg: 99 })).toEqual([])
  })
})

describe('stessaPersona', () => {
  const paziente = { nome: 'Mario', cognome: 'Rossi', dataNascita: '1990-01-01' }

  it('ignora maiuscole, spazi, accenti e ordine di nome e cognome', () => {
    expect(stessaPersona({ nome: ' ROSSI', cognome: 'mario  ', dataNascita: '1990-01-01' }, paziente)).toBe(true)
    expect(stessaPersona({ nome: 'Nicolo', cognome: 'D’Angelo', dataNascita: '1990-01-01' }, { ...paziente, nome: 'Nicolò', cognome: "D'Angelo" })).toBe(true)
  })

  it('nome o data di nascita diversi sono un’altra persona', () => {
    expect(stessaPersona({ nome: 'Maria', cognome: 'Rossi', dataNascita: '1990-01-01' }, paziente)).toBe(false)
    expect(stessaPersona({ nome: 'Mario', cognome: 'Rossi', dataNascita: '1990-01-02' }, paziente)).toBe(false)
  })

  it('la data di nascita assente non è una differenza, il nome assente si controlla con la data', () => {
    expect(stessaPersona({ nome: 'Mario', cognome: 'Rossi', dataNascita: null }, paziente)).toBe(true)
    expect(stessaPersona({ nome: '', cognome: '', dataNascita: '1990-01-01' }, paziente)).toBe(true)
    expect(stessaPersona({ nome: '', cognome: '', dataNascita: null }, paziente)).toBe(false)
  })

  it('conta gli esami che non si leggono', () => {
    expect(leggiCsvBia(csv([{}, { ExamDate: '2026-03-01' }, { Rz: 'n/d' }]))).toMatchObject({ tipo: 'letto', scartati: 2 })
  })
  it('una nascita assente in una riga non fa due pazienti', () => {
    expect(leggiCsvBia(csv([{ BirthDate: '' }, {}]))).toMatchObject({ tipo: 'letto', persona: { dataNascita: '1990-01-01' } })
  })
  it('peso e altezza fuori dai limiti contano come assenti', () => {
    const esito = leggiCsvBia(csv([{ Height: '1,78', Weight: '800' }]))
    expect(esito).toMatchObject({ esami: [{ valori: { altezzaEsameCm: null, pesoEsameKg: null }, mancanti: ['Peso dell’esame', 'Altezza dell’esame'] }] })
  })
})
