export type VistaAgenda = 'MESE' | 'SETTIMANA' | 'GIORNO'

/** Pixel per ora della griglia oraria e ora di origine (07:00). */
export const PX_PER_ORA = 64
export const ORA_ORIGINE_MIN = 7 * 60
/** La griglia finisce alle 20:00. */
export const ORA_FINE_MIN = 20 * 60
/** Durata con cui sta in griglia un impegno che non ne ha (promemoria con orario). */
const DURATA_SENZA_FINE = 30

/** Anticipi tra cui scegliere per la notifica di un evento (minuti prima dell'inizio). */
export const ANTICIPO_NOTIFICA_DEFAULT = 45
export const ANTICIPI_NOTIFICA: { valore: number; etichetta: string }[] = [
  { valore: 120, etichetta: '2 ore' },
  { valore: 60, etichetta: '1 ora' },
  { valore: 45, etichetta: '45 minuti' },
  { valore: 30, etichetta: '30 minuti' },
  { valore: 15, etichetta: '15 minuti' },
]

const MESI = ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno', 'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre']
const GIORNI_BREVI = ['Dom', 'Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab']

// Tutta l'aritmetica usa Date con componenti locali: mai new Date('YYYY-MM-DD') (UTC).
function daIso(iso: string): Date {
  const [anno, mese, giorno] = iso.split('-').map(Number)
  return new Date(anno, mese - 1, giorno)
}

function aIso(d: Date): string {
  return `${String(d.getFullYear()).padStart(4, '0')}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

export function aggiungiGiorni(iso: string, n: number): string {
  const [anno, mese, giorno] = iso.split('-').map(Number)
  return aIso(new Date(anno, mese - 1, giorno + n))
}

/** Lunedì della settimana che contiene la data. */
export function inizioSettimana(iso: string): string {
  const giornoSettimana = daIso(iso).getDay() // 0 = domenica
  return aggiungiGiorni(iso, -((giornoSettimana + 6) % 7))
}

export function giorniDellaSettimana(iso: string): string[] {
  const lunedi = inizioSettimana(iso)
  return Array.from({ length: 7 }, (_, i) => aggiungiGiorni(lunedi, i))
}

/** Celle del mese: multiplo di 7, da lunedì, con i giorni dei mesi adiacenti. */
export function celleDelMese(iso: string): string[] {
  const [anno, mese] = iso.split('-').map(Number)
  const prefisso = `${String(anno).padStart(4, '0')}-${String(mese).padStart(2, '0')}`
  const ultimoGiorno = new Date(anno, mese, 0).getDate()
  const inizio = inizioSettimana(`${prefisso}-01`)
  const fine = aggiungiGiorni(inizioSettimana(`${prefisso}-${String(ultimoGiorno).padStart(2, '0')}`), 6)
  const celle: string[] = []
  for (let g = inizio; g <= fine; g = aggiungiGiorni(g, 1)) celle.push(g)
  return celle
}

export function intervalloVisibile(vista: VistaAgenda, riferimento: string): { da: string; a: string } {
  if (vista === 'GIORNO') return { da: riferimento, a: riferimento }
  if (vista === 'SETTIMANA') {
    const giorni = giorniDellaSettimana(riferimento)
    return { da: giorni[0], a: giorni[6] }
  }
  const celle = celleDelMese(riferimento)
  return { da: celle[0], a: celle[celle.length - 1] }
}

/** 570 -> `'09:30'`. */
export function oraDaMinuti(minuti: number): string {
  return `${String(Math.floor(minuti / 60)).padStart(2, '0')}:${String(minuti % 60).padStart(2, '0')}`
}

/** `'09:30'` -> 570. */
export function minutiDaOra(ora: string): number {
  const [h, m] = ora.split(':').map(Number)
  return h * 60 + m
}

export function posizioneEvento(ora: string, durataMinuti: number): { topPx: number; altezzaPx: number } {
  return {
    topPx: ((minutiDaOra(ora) - ORA_ORIGINE_MIN) * PX_PER_ORA) / 60,
    altezzaPx: (durataMinuti * PX_PER_ORA) / 60,
  }
}

/** Posto di un impegno con orario nella griglia: ritagliato nelle 07:00–20:00, mai fuori e mai sotto i 15 minuti. */
export function ritagliaInGriglia(oraInizio: string, durataMinuti: number | null) {
  const inizio = minutiDaOra(oraInizio)
  const inizioMin = Math.min(Math.max(inizio, ORA_ORIGINE_MIN), ORA_FINE_MIN - 15)
  const fineMin = Math.min(Math.max(inizio + (durataMinuti ?? DURATA_SENZA_FINE), inizioMin + 15), ORA_FINE_MIN)
  return { inizioMin, fineMin, ...posizioneEvento(oraDaMinuti(inizioMin), fineMin - inizioMin) }
}

/** Linea dell'ora corrente, o `null` se `minuti` è fuori dalla griglia. */
export function lineaAdesso(minuti: number): { ora: string; top: number } | null {
  if (minuti < ORA_ORIGINE_MIN || minuti >= ORA_FINE_MIN) return null
  return { ora: oraDaMinuti(minuti), top: ((minuti - ORA_ORIGINE_MIN) * PX_PER_ORA) / 60 }
}

/** Vero se l'etichetta dell'ora corrente finirebbe sopra quella dell'ora intera `h` (con `h` = 9 le 09:00). */
export function oraCoperta(h: number, adesso: { top: number } | null): boolean {
  if (!adesso) return false
  const distanza = adesso.top - ((h * 60 - ORA_ORIGINE_MIN) * PX_PER_ORA) / 60
  return distanza > -10 && distanza < 30
}

/** `scrollTop` iniziale della griglia: un'ora prima di adesso, o le 08:00 se oggi non è mostrato (`null`). */
export function scorrimentoIniziale(minutiAdesso: number | null): number {
  const minuto = minutiAdesso === null ? 8 * 60 : minutiAdesso - 60
  return Math.max(((minuto - ORA_ORIGINE_MIN) * PX_PER_ORA) / 60, 0)
}

/**
 * Gruppi di sovrapposizione transitiva (intervalli semiaperti [inizio, fine)), in ordine di orario.
 */
export function raggruppaSovrapposti<T extends { inizioMin: number; fineMin: number }>(eventi: T[]): T[][] {
  const ordinati = [...eventi].sort((a, b) => a.inizioMin - b.inizioMin || a.fineMin - b.fineMin)
  const gruppi: T[][] = []
  let fineGruppo = -Infinity
  for (const evento of ordinati) {
    if (evento.inizioMin >= fineGruppo) gruppi.push([])
    gruppi[gruppi.length - 1].push(evento)
    fineGruppo = Math.max(fineGruppo, evento.fineMin)
  }
  return gruppi
}

/**
 * Assegna una corsia a ogni evento. Dentro il suo gruppo di sovrapposizione ciascuno
 * prende la prima corsia libera; `corsie` è il numero di corsie del gruppo.
 */
export function impaginaSovrapposizioni<T extends { inizioMin: number; fineMin: number }>(
  eventi: T[],
): Array<T & { corsia: number; corsie: number }> {
  return raggruppaSovrapposti(eventi).flatMap((gruppo) => {
    const fineCorsie: number[] = []
    const assegnati = gruppo.map((evento) => {
      let corsia = fineCorsie.findIndex((fine) => fine <= evento.inizioMin)
      if (corsia === -1) corsia = fineCorsie.length
      fineCorsie[corsia] = evento.fineMin
      return { ...evento, corsia }
    })
    return assegnati.map((e) => ({ ...e, corsie: fineCorsie.length }))
  })
}

/** Minuti di griglia occupati dalla riga del nome (16 px su 64 px l'ora). */
const MINUTI_NOME = 15

/**
 * Gruppi di sovrapposti in cui, con lo sfalsamento, un impegno coprirebbe il nome di un altro.
 * Un nome coperto conta solo se `daLeggere`: quello di un annullato può restare sotto.
 */
export function gruppiConNomiCoperti<T extends { inizioMin: number; fineMin: number }>(
  eventi: T[],
  daLeggere: (evento: T) => boolean,
): T[][] {
  return raggruppaSovrapposti(eventi).filter((gruppo) => {
    const corsie = impaginaSovrapposizioni(gruppo)
    return corsie.some((sotto) =>
      daLeggere(sotto)
      && corsie.some((sopra) => sopra.corsia > sotto.corsia && sopra.inizioMin < sotto.inizioMin + MINUTI_NOME && sopra.fineMin > sotto.inizioMin),
    )
  })
}

/** Rientro di ogni corsia successiva, in % della colonna, e larghezza minima di un evento. */
const RIENTRO_CORSIA_PCT = 22
const LARGHEZZA_MIN_PCT = 56

/**
 * Posizione orizzontale di un evento nella sua colonna. Gli eventi sovrapposti non si dividono la
 * colonna in strisce strette (testo illeggibile): si sfalsano a cascata, ciascuno rientrato rispetto
 * al precedente e disegnato sopra di lui, così il titolo resta leggibile per quasi tutta la larghezza.
 */
export function stileCorsia(corsia: number, corsie: number): { left: string; width: string; zIndex: number } {
  if (corsie <= 1) return { left: '0%', width: '100%', zIndex: 1 }
  const rientro = Math.min(RIENTRO_CORSIA_PCT, (100 - LARGHEZZA_MIN_PCT) / (corsie - 1))
  const left = corsia * rientro
  return { left: `${left}%`, width: `${100 - left}%`, zIndex: corsia + 1 }
}

/**
 * Vista Giorno: c'è spazio per affiancare in parti uguali fino a tre impegni sovrapposti;
 * da quattro si torna alla cascata.
 */
export function stileAffiancato(corsia: number, corsie: number): { left: string; width: string; zIndex: number } {
  if (corsie > 3) return stileCorsia(corsia, corsie)
  return { left: `${(corsia * 100) / corsie}%`, width: `${100 / corsie}%`, zIndex: corsia + 1 }
}

export function etichettaPeriodo(vista: VistaAgenda, riferimento: string): string {
  const [anno, mese, giorno] = riferimento.split('-').map(Number)
  if (vista === 'MESE') {
    const nome = MESI[mese - 1]
    return `${nome.charAt(0).toUpperCase()}${nome.slice(1)} ${anno}`
  }
  if (vista === 'GIORNO') {
    return `${GIORNI_BREVI[daIso(riferimento).getDay()]} ${giorno} ${MESI[mese - 1]} ${anno}`
  }
  const giorni = giorniDellaSettimana(riferimento)
  const [aA, aM, aG] = giorni[0].split('-').map(Number)
  const [bA, bM, bG] = giorni[6].split('-').map(Number)
  if (aA !== bA) return `${aG} ${MESI[aM - 1]} ${aA} – ${bG} ${MESI[bM - 1]} ${bA}`
  if (aM !== bM) return `${aG} ${MESI[aM - 1]} – ${bG} ${MESI[bM - 1]} ${bA}`
  return `${aG} – ${bG} ${MESI[bM - 1]} ${bA}`
}

/** Minuto dalla mezzanotte scelto cliccando a `offsetY` px dall’alto della griglia: la mezz’ora precedente, tra 07:00 e 19:30. */
export function minutoDaPosizione(offsetY: number): number {
  const minuto = ORA_ORIGINE_MIN + Math.floor((offsetY * 2) / PX_PER_ORA) * 30
  return Math.min(Math.max(minuto, ORA_ORIGINE_MIN), 19 * 60 + 30)
}

/** Data odierna ISO con componenti locali. */
export function oggiIso(adesso: Date = new Date()): string {
  return aIso(adesso)
}

/** Sposta una data di `n` mesi (negativo = indietro), riducendo il giorno se il mese di arrivo è più corto. */
export function aggiungiMesi(iso: string, n: number): string {
  const [anno, mese, giorno] = iso.split('-').map(Number)
  const ultimoGiorno = new Date(anno, mese - 1 + n + 1, 0).getDate()
  return aIso(new Date(anno, mese - 1 + n, Math.min(giorno, ultimoGiorno)))
}
