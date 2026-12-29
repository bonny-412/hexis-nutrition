import type { Bia } from '@/api/pazienti'

/**
 * Lettura del CSV esportato da BodyGram (webapp e app danno lo stesso file): una riga per esame, con tutti
 * gli esami del paziente. Quello che non è scritto come ci si aspetta non si indovina: resta vuoto e si dice.
 */

export type ValoriBia = Omit<Bia, 'origine'>

export interface EsameBia {
  /** AAAA-MM-GG */
  data: string
  /** HH:MM, vuota se assente */
  ora: string
  valori: ValoriBia
  /** Etichette dei valori assenti nel file. */
  mancanti: string[]
}

/** Solo per controllare che il file sia del paziente giusto: non si salva e non si invia. */
export interface PersonaCsv {
  nome: string
  cognome: string
  dataNascita: string | null
}

export type EsitoCsv =
  /** Esami dal più recente. */
  | { tipo: 'letto'; persona: PersonaCsv; esami: EsameBia[]; /** Righe con data, resistenza o reattanza illeggibili. */ scartati: number }
  | { tipo: 'piu-pazienti' }
  | { tipo: 'senza-esami' }
  | { tipo: 'sconosciuto' }

const COLONNE_NECESSARIE = ['Name', 'Surname', 'ExamDate', 'Weight', 'Height', 'Rz', 'Xc']

type CampoFacoltativo = Exclude<keyof ValoriBia, 'dataEsame' | 'rzOhm' | 'xcOhm' | 'idratazionePerc' | 'indiceNutrizionale'>

// I limiti di BiaRequest.java servono solo qui: peso e altezza dell'esame non hanno un campo da correggere a mano.
const VALORI_FACOLTATIVI: Array<{ campo: CampoFacoltativo; colonna: string; etichetta: string; decimali?: number; limiti?: [number, number] }> = [
  { campo: 'pesoEsameKg', colonna: 'Weight', etichetta: 'Peso dell’esame', decimali: 2, limiti: [0, 500] },
  { campo: 'altezzaEsameCm', colonna: 'Height', etichetta: 'Altezza dell’esame', limiti: [50, 300] },
  { campo: 'angoloFase', colonna: 'PA', etichetta: 'Angolo di fase' },
  { campo: 'massaGrassaKg', colonna: 'FM', etichetta: 'Massa grassa' },
  { campo: 'massaMagraKg', colonna: 'FFM', etichetta: 'Massa magra' },
  { campo: 'massaMuscoloScheletricaKg', colonna: 'SMM', etichetta: 'Massa muscolo-scheletrica' },
  { campo: 'acquaTotaleL', colonna: 'TBW', etichetta: 'Acqua totale' },
  { campo: 'acquaExtracellulareL', colonna: 'ECW', etichetta: 'Acqua extracellulare' },
  { campo: 'metabolismoBasaleKcal', colonna: 'BMR', etichetta: 'Metabolismo basale' },
  { campo: 'tessutoMagroBracciaKg', colonna: 'aLST', etichetta: 'Tessuto magro delle braccia' },
  { campo: 'tessutoMagroGambeKg', colonna: 'lLST', etichetta: 'Tessuto magro delle gambe' },
]

/** Righe non vuote divise in celle; `null` se le virgolette non si chiudono. */
function righeDi(testo: string): string[][] | null {
  const righe: string[][] = []
  let riga: string[] = []
  let cella = ''
  let traVirgolette = false
  const chiudiRiga = () => {
    riga.push(cella)
    cella = ''
    if (riga.some((c) => c.trim())) righe.push(riga)
    riga = []
  }
  for (let i = 0; i < testo.length; i++) {
    const c = testo[i]
    if (traVirgolette) {
      if (c !== '"') cella += c
      else if (testo[i + 1] === '"') cella += testo[++i]
      else traVirgolette = false
    } else if (c === '"' && !cella) traVirgolette = true
    else if (c === ';') {
      riga.push(cella)
      cella = ''
    } else if (c === '\n') chiudiRiga()
    else if (c !== '\r') cella += c
  }
  if (traVirgolette) return null
  chiudiRiga()
  return righe
}

/** Numero all'italiana (`2.886,6`). BodyGram scrive `0` quando non ha calcolato il valore. */
function numero(testo: string | undefined, decimali = 1): number | null {
  const pulito = testo?.trim() ?? ''
  if (!/^(\d{1,3}(\.\d{3})+|\d+)(,\d+)?$/.test(pulito)) return null
  const fattore = 10 ** decimali
  const valore = Number(pulito.replaceAll('.', '').replace(',', '.'))
  return Math.round(Number((valore * fattore).toPrecision(12))) / fattore || null
}

function dataValida(anno: string, mese: string, giorno: string): string | null {
  const iso = `${anno}-${mese}-${giorno}`
  const data = new Date(`${iso}T00:00:00Z`)
  return !Number.isNaN(data.getTime()) && data.toISOString().startsWith(iso) ? iso : null
}

function dataEsame(testo: string): string | null {
  const m = /^(\d{2})\/(\d{2})\/(\d{2})$/.exec(testo.trim())
  return m && dataValida(`20${m[3]}`, m[2], m[1])
}

function dataNascita(testo: string | undefined): string | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(testo?.trim() ?? '')
  return m && dataValida(m[1], m[2], m[3])
}

/** Parole del nome in ordine alfabetico, senza maiuscole, accenti e punteggiatura. */
function chiaveNome(...parti: string[]): string {
  return parti.join(' ').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()
    .split(/[^\p{L}]+/u).filter(Boolean).sort().join(' ')
}

export function leggiCsvBia(testo: string): EsitoCsv {
  const righe = righeDi(testo.replace(/^\uFEFF/, ''))
  if (!righe?.length) return { tipo: 'sconosciuto' }

  const intestazione = righe[0].map((c) => c.trim())
  if (COLONNE_NECESSARIE.some((c) => !intestazione.includes(c))) return { tipo: 'sconosciuto' }
  if (righe.some((r) => r.length !== intestazione.length)) return { tipo: 'sconosciuto' }

  const record = righe.slice(1).map((r) => Object.fromEntries(intestazione.map((c, i) => [c, r[i]])) as Partial<Record<string, string>>)
  const persone = record.map((r): PersonaCsv => ({
    nome: r.Name?.trim() ?? '', cognome: r.Surname?.trim() ?? '', dataNascita: dataNascita(r.BirthDate),
  }))
  const nascite = new Set(persone.flatMap((p) => p.dataNascita ?? []))
  if (nascite.size > 1 || new Set(persone.map((p) => `${chiaveNome(p.nome)}|${chiaveNome(p.cognome)}`)).size > 1) return { tipo: 'piu-pazienti' }

  const esami = record.flatMap((r): EsameBia[] => {
    const data = dataEsame(r.ExamDate ?? '')
    const rzOhm = numero(r.Rz)
    const xcOhm = numero(r.Xc)
    if (!data || rzOhm === null || xcOhm === null) return []

    const letti = VALORI_FACOLTATIVI.map((v) => {
      const valore = numero(r[v.colonna], v.decimali)
      const fuori = valore !== null && v.limiti && (valore < v.limiti[0] || valore > v.limiti[1])
      return { ...v, valore: fuori ? null : valore }
    })
    return [{
      data,
      ora: /^\d{2}:\d{2}/.exec(r.ExamHour?.trim() ?? '')?.[0] ?? '',
      valori: {
        dataEsame: data, rzOhm, xcOhm,
        // Nel CSV le loro colonne sono sempre a zero: si scrivono a mano.
        idratazionePerc: null, indiceNutrizionale: null,
        ...(Object.fromEntries(letti.map((v) => [v.campo, v.valore])) as Pick<ValoriBia, CampoFacoltativo>),
      },
      mancanti: letti.filter((v) => v.valore === null).map((v) => v.etichetta),
    }]
  })
  if (!esami.length) return { tipo: 'senza-esami' }

  esami.sort((a, b) => `${b.data} ${b.ora}`.localeCompare(`${a.data} ${a.ora}`))
  return { tipo: 'letto', persona: { ...persone[0], dataNascita: [...nascite][0] ?? null }, esami, scartati: record.length - esami.length }
}

/** Indice dell'esame da proporre: l'ultimo del giorno della visita, altrimenti il più recente. */
export function esameIniziale(esami: EsameBia[], dataVisita: string): number {
  return Math.max(0, esami.findIndex((e) => e.data === dataVisita))
}

const oltre = (differenza: number, tolleranza: number) => Math.abs(differenza) > tolleranza + 1e-9

/** Numeri che non tornano tra loro: avvisi, non errori. */
export function incoerenze(valori: ValoriBia): string[] {
  const { pesoEsameKg, massaGrassaKg, massaMagraKg, angoloFase, rzOhm, xcOhm } = valori
  const avvisi: string[] = []
  if (pesoEsameKg !== null && massaGrassaKg !== null && massaMagraKg !== null && oltre(massaGrassaKg + massaMagraKg - pesoEsameKg, 0.3)) {
    avvisi.push('Massa grassa e massa magra insieme non danno il peso dell’esame.')
  }
  if (angoloFase !== null && oltre((Math.atan(xcOhm / rzOhm) * 180) / Math.PI - angoloFase, 0.15)) {
    avvisi.push('L’angolo di fase non corrisponde a resistenza e reattanza.')
  }
  return avvisi
}

/** Un dato assente nel file non è una differenza, ma almeno uno tra nome e data di nascita deve confermare la persona. */
export function stessaPersona(persona: PersonaCsv, paziente: { nome: string; cognome: string; dataNascita: string }): boolean {
  const nomeCsv = chiaveNome(persona.nome, persona.cognome)
  if (!nomeCsv && !persona.dataNascita) return false
  return (!nomeCsv || nomeCsv === chiaveNome(paziente.nome, paziente.cognome))
    && (!persona.dataNascita || persona.dataNascita === paziente.dataNascita)
}
