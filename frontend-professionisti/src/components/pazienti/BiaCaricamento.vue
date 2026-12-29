<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import type { AcceptableValue } from 'reka-ui'
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from '@/components/ui/accordion'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Activity, FileSpreadsheet, PencilLine, TriangleAlert, Upload, X } from '@lucide/vue'
import type { Bia } from '@/api/pazienti'
import { oggiIso } from '@/utils/agenda'
import { esameIniziale, incoerenze, leggiCsvBia, stessaPersona, type EsameBia, type PersonaCsv } from '@/utils/csvBia'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import { numeroItalianoOpzionale } from '@/utils/validators'

const props = defineProps<{
  datiIniziali?: Bia | null
  /** Per riconoscere il file di un'altra persona; con l'anagrafica incompleta il controllo aspetta. */
  paziente?: { nome: string; cognome: string; dataNascita: string | null }
  /** Quello che c'è scritto adesso nella visita, per segnalare le differenze con l'esame. */
  visita: { dataVisita: string; altezzaCm: number | null; pesoKg: number | null }
}>()

const emit = defineEmits<{
  /** Peso e altezza dell'esame caricato; vuoto quando la BIA viene tolta. */
  misure: [{ pesoKg?: number; altezzaCm?: number }]
}>()

type Campo = Exclude<keyof Bia, 'origine' | 'dataEsame' | 'pesoEsameKg' | 'altezzaEsameCm'>
interface DefinizioneCampo { campo: Campo; etichetta: string; unita: string; min?: number; max: number; esempio: string }

// Nell'ordine del referto di BodyGram, per controllarli scorrendo i due fogli insieme. Limiti di BiaRequest.java.
const GRUPPI: Array<{ titolo: string; nota?: string; campi: DefinizioneCampo[] }> = [
  {
    titolo: 'Misure',
    campi: [
      { campo: 'rzOhm', etichetta: 'Resistenza RZ', unita: 'Ω', max: 2000, esempio: '480,0' },
      { campo: 'xcOhm', etichetta: 'Reattanza XC', unita: 'Ω', max: 500, esempio: '58,0' },
      { campo: 'angoloFase', etichetta: 'Angolo di fase', unita: '°', max: 30, esempio: '6,9' },
    ],
  },
  {
    titolo: 'Acqua',
    campi: [
      { campo: 'acquaTotaleL', etichetta: 'Acqua totale', unita: 'L', max: 300, esempio: '45,0' },
      { campo: 'acquaExtracellulareL', etichetta: 'Acqua extracellulare', unita: 'L', max: 300, esempio: '18,0' },
    ],
  },
  {
    titolo: 'Composizione e metabolismo',
    campi: [
      { campo: 'massaMagraKg', etichetta: 'Massa magra', unita: 'kg', max: 500, esempio: '61,0' },
      { campo: 'massaGrassaKg', etichetta: 'Massa grassa', unita: 'kg', max: 500, esempio: '15,0' },
      { campo: 'massaMuscoloScheletricaKg', etichetta: 'Massa muscolo-scheletrica', unita: 'kg', max: 500, esempio: '32,0' },
      { campo: 'metabolismoBasaleKcal', etichetta: 'Metabolismo basale', unita: 'kcal', min: 300, max: 15000, esempio: '1700' },
      { campo: 'tessutoMagroBracciaKg', etichetta: 'Tessuto magro delle braccia', unita: 'kg', max: 500, esempio: '7,0' },
      { campo: 'tessutoMagroGambeKg', etichetta: 'Tessuto magro delle gambe', unita: 'kg', max: 500, esempio: '21,0' },
    ],
  },
  {
    titolo: 'Solo sul referto',
    nota: 'Il CSV non li contiene. Nel referto sono in alto, accanto al peso.',
    campi: [
      { campo: 'idratazionePerc', etichetta: 'Idratazione tissutale', unita: '%', max: 100, esempio: '73,0' },
      { campo: 'indiceNutrizionale', etichetta: 'Indice nutrizionale CHI', unita: 'mg/24h/m', max: 10000, esempio: '1100' },
    ],
  },
]
const CAMPI = GRUPPI.flatMap((g) => g.campi)
const OBBLIGATORI: Partial<Record<Campo, string>> = {
  rzOhm: 'La resistenza è obbligatoria.',
  xcOhm: 'La reattanza è obbligatoria.',
}

type Valori = Record<Campo, string>
type Esame = Pick<Bia, 'dataEsame' | 'pesoEsameKg' | 'altezzaEsameCm'>
const SENZA_ESAME: Esame = { dataEsame: null, pesoEsameKg: null, altezzaEsameCm: null }

const testo = (n: number | null | undefined) => (n == null ? '' : String(n).replace('.', ','))
const valoriDa = (dati?: Partial<Bia> | null) => Object.fromEntries(CAMPI.map(({ campo }) => [campo, testo(dati?.[campo])])) as Valori

const aperto = ref('')
const compilata = ref(!!props.datiIniziali)
const origine = ref<Bia['origine']>(props.datiIniziali?.origine ?? 'MANUALE')
const esame = ref<Esame>(props.datiIniziali
  ? { dataEsame: props.datiIniziali.dataEsame, pesoEsameKg: props.datiIniziali.pesoEsameKg, altezzaEsameCm: props.datiIniziali.altezzaEsameCm }
  : SENZA_ESAME)
const valori = reactive<Valori>(valoriDa(props.datiIniziali))
/** Valori com'erano appena caricati: se sono diversi, qualcuno li ha corretti a mano. */
let caricati = JSON.stringify(valori)
const file = ref<{ nome: string; persona: PersonaCsv; esami: EsameBia[]; scartati: number; scelto: number } | null>(null)

/** Un punto ancora nel campo è un decimale: quello delle migliaia sparisce appena si riconosce. */
const conVirgola = (valore: string) => valore.replace('.', ',')

const presente = computed(() => compilata.value && CAMPI.some(({ campo }) => valori[campo] !== ''))
const numeri = computed(() => Object.fromEntries(
  CAMPI.map(({ campo }) => [campo, numeroItalianoOpzionale(conVirgola(valori[campo])) ?? null]),
) as Record<Campo, number | null>)

// --- Lettura del file ---
const DIMENSIONE_MAX = 1024 * 1024
const ERRORI_FILE = {
  'piu-pazienti': 'Questo file contiene più pazienti. Da BodyGram esporta solo gli esami di questo paziente.',
  'senza-esami': 'In questo file non ci sono esami con resistenza e reattanza.',
  sconosciuto: 'Non riesco a leggere questo file. Scaricalo di nuovo da BodyGram e caricalo senza aprirlo e risalvarlo.',
}
const erroreFile = ref('')
const trascinando = ref(false)
const inputFile = ref<HTMLInputElement | null>(null)
let lettura = 0

async function leggi(lista: FileList | null | undefined) {
  if (!lista?.length) return
  const questa = ++lettura
  const scelto = lista[0]!
  erroreFile.value = ''
  if (lista.length > 1) erroreFile.value = 'Carica un file alla volta: ogni visita ha un solo esame.'
  else if (/\.pdf$/i.test(scelto.name)) erroreFile.value = 'Serve il file CSV, non il PDF.'
  else if (!/\.csv$/i.test(scelto.name)) erroreFile.value = 'Serve il file CSV esportato da BodyGram.'
  else if (scelto.size > DIMENSIONE_MAX) erroreFile.value = 'Il file è troppo grande per un’esportazione di BodyGram. Controlla di aver scelto quello giusto.'
  if (erroreFile.value) return

  let contenuto = ''
  try {
    contenuto = new TextDecoder('utf-8', { fatal: true }).decode(await scelto.arrayBuffer())
  } catch {
    // Contenuto vuoto: finisce tra i file non riconosciuti.
  }
  if (questa !== lettura) return
  const esito = leggiCsvBia(contenuto)
  if (esito.tipo !== 'letto') {
    erroreFile.value = ERRORI_FILE[esito.tipo]
    return
  }
  const indice = esameIniziale(esito.esami, props.visita.dataVisita)
  seNonCorretti('sostituire', () => {
    file.value = { nome: scelto.name, persona: esito.persona, esami: esito.esami, scartati: esito.scartati, scelto: indice }
    applicaEsame()
    fuocoSu(riepilogo)
  })
}

function onScelta(evento: Event) {
  const input = evento.target as HTMLInputElement
  void leggi(input.files)
  input.value = ''
}

function onDrop(evento: DragEvent) {
  trascinando.value = false
  void leggi(evento.dataTransfer?.files)
}

function onDragLeave(evento: DragEvent) {
  if (!(evento.currentTarget as HTMLElement).contains(evento.relatedTarget as Node | null)) trascinando.value = false
}

// --- Compilare, cambiare esame, togliere ---
function imposta(nuovi: Valori) {
  Object.assign(valori, nuovi)
  caricati = JSON.stringify(valori)
  controllati.clear()
  tentato.value = false
}

function applicaEsame() {
  const { valori: letti } = file.value!.esami[file.value!.scelto]!
  compilata.value = true
  origine.value = 'CSV'
  esame.value = { dataEsame: letti.dataEsame, pesoEsameKg: letti.pesoEsameKg, altezzaEsameCm: letti.altezzaEsameCm }
  imposta(valoriDa(letti))
  emit('misure', { pesoKg: letti.pesoEsameKg ?? undefined, altezzaCm: letti.altezzaEsameCm ?? undefined })
}

function onEsameCambiato(valore: AcceptableValue) {
  const indice = Number(valore)
  if (!file.value || indice === file.value.scelto) return
  seNonCorretti('sostituire', () => {
    file.value!.scelto = indice
    applicaEsame()
  })
}

function inserisciAMano() {
  erroreFile.value = ''
  compilata.value = true
  void nextTick(() => document.getElementById('bia-rzOhm')?.focus())
}

function togli() {
  seNonCorretti('togliere', () => {
    lettura++
    compilata.value = false
    origine.value = 'MANUALE'
    esame.value = SENZA_ESAME
    file.value = null
    erroreFile.value = ''
    imposta(valoriDa())
    emit('misure', {})
    fuocoSu(area)
  })
}

// Il pulsante appena premuto sparisce: senza questo il fuoco tornerebbe all'inizio della pagina.
const riepilogo = ref<HTMLElement | null>(null)
const area = ref<HTMLElement | null>(null)
function fuocoSu(elemento: typeof riepilogo) {
  void nextTick(() => elemento.value?.focus({ preventScroll: true }))
}

const inSospeso = ref<{ tipo: 'sostituire' | 'togliere'; esegui: () => void } | null>(null)
const confermaAperta = ref(false)
function seNonCorretti(tipo: 'sostituire' | 'togliere', esegui: () => void) {
  if (JSON.stringify(valori) === caricati) return esegui()
  inSospeso.value = { tipo, esegui }
  confermaAperta.value = true
}

// --- Campi ---
const MARCATORE_INVISIBILE = '\u200B'

/**
 * Come `filtraDecimaleItaliano`, ma con un decimale, cinque cifre intere e «1.486,4» letto come migliaia, incollato o
 * digitato. Dopo «1.4» non si sa ancora se il punto separi le migliaia: resta com'è finché non si capisce o si esce.
 */
function filtra(valore: string): string {
  const inDubbio = /^\s*([1-9]\d{0,2}\.\d{0,2})\s*$/.exec(valore)
  if (inDubbio) return inDubbio[1]!
  const senzaMigliaia = /^\s*[1-9]\d{0,2}(\.\d{3})+(,|\s*$)/.test(valore) ? valore.replaceAll('.', '') : valore
  const [intero = '', ...resto] = senzaMigliaia.replaceAll('.', ',').replace(/[^\d,]/g, '').split(',')
  return resto.length ? `${intero.slice(0, 5)},${resto.join('').slice(0, 1)}` : intero.slice(0, 5)
}

async function onInput(campo: Campo, valore: string | number) {
  const grezzo = String(valore)
  // Un meno incollato resta visibile e blocca: toglierlo cambierebbe il valore di nascosto.
  const negativo = grezzo.trim().startsWith('-')
  const filtrato = `${negativo ? '-' : ''}${filtra(grezzo)}`
  if (negativo) controllati.add(campo)
  if (filtrato === valori[campo]) {
    valori[campo] = `${filtrato}${MARCATORE_INVISIBILE}`
    await nextTick()
  }
  valori[campo] = filtrato
}

function onUscita(campo: Campo) {
  valori[campo] = conVirgola(valori[campo])
  controllati.add(campo)
}

/** Campi già lasciati: il loro errore compare all'uscita e poi segue quello che si scrive. */
const controllati = reactive(new Set<Campo>())
const tentato = ref(false)

function erroreDi({ campo, min, max }: DefinizioneCampo): string | undefined {
  const valore = conVirgola(valori[campo])
  if (!valore) return OBBLIGATORI[campo]
  if (/^\d+,\d{2,}$/.test(valore)) return 'Usa un solo decimale (es. 45,5).'
  if (!/^\d+(,\d)?$/.test(valore)) return 'Inserisci un numero valido (es. 45,5).'
  const n = numeri.value[campo]!
  if (n <= 0) return 'Il valore deve essere maggiore di zero.'
  if (min && n < min) return `Il valore non può essere sotto ${min}.`
  if (n > max) return `Il valore non può superare ${max.toLocaleString('it-IT')}.`
  const { acquaTotaleL } = numeri.value
  if (campo === 'acquaExtracellulareL' && acquaTotaleL !== null && n > acquaTotaleL) return 'Non può superare l’acqua totale.'
  return undefined
}

const errori = computed(() => {
  const visibili: Partial<Record<Campo, string>> = {}
  if (!presente.value) return visibili
  for (const definizione of CAMPI) {
    const { campo } = definizione
    if (!tentato.value && !(controllati.has(campo) && valori[campo])) continue
    const messaggio = erroreDi(definizione)
    if (messaggio) visibili[campo] = messaggio
  }
  return visibili
})

// --- Avvisi: si può salvare lo stesso ---
const dataLeggibile = (iso: string) => formattaDataItalianaConMese(iso).replace(/^0/, '')
const esameFuturo = computed(() => !!esame.value.dataEsame && esame.value.dataEsame > oggiIso())

const avvisi = computed(() => {
  if (!presente.value) return []
  const { dataEsame, pesoEsameKg, altezzaEsameCm } = esame.value
  const { dataVisita, pesoKg, altezzaCm } = props.visita
  const elenco: string[] = []
  const scartati = file.value?.scartati ?? 0
  if (scartati) {
    elenco.push(`${scartati === 1 ? 'Un esame del file non si legge' : `${scartati} esami del file non si leggono`}: data, resistenza o reattanza non valide. Controlla che quello scelto sia giusto.`)
  }
  if (dataEsame && esameFuturo.value) {
    elenco.push(`L’esame ha una data futura, ${dataLeggibile(dataEsame)}: la data non verrà salvata.`)
  } else if (dataEsame && dataVisita && dataEsame !== dataVisita) {
    elenco.push(`L’esame è ${conArticolo('del', dataLeggibile(dataEsame))}, la visita ${conArticolo('del', dataLeggibile(dataVisita))}.`)
  }
  if (pesoEsameKg !== null && pesoKg !== null && pesoEsameKg !== pesoKg) {
    elenco.push(`Il peso dell’esame è ${testo(pesoEsameKg)} kg, quello della visita ${testo(pesoKg)} kg.`)
  }
  if (altezzaEsameCm !== null && altezzaCm !== null && Math.round(altezzaEsameCm) !== altezzaCm) {
    elenco.push(`L’altezza dell’esame è ${testo(altezzaEsameCm)} cm, quella della visita ${testo(altezzaCm)} cm.`)
  }
  const scritti = new Set(CAMPI.filter(({ campo }) => valori[campo]).map((c) => c.etichetta))
  const mancanti = file.value?.esami[file.value.scelto]?.mancanti.filter((m) => !scritti.has(m)) ?? []
  if (mancanti.length) elenco.push(`Nel file ${mancanti.length === 1 ? 'manca o non è valido' : 'mancano o non sono validi'}: ${mancanti.join(', ')}.`)
  const { rzOhm, xcOhm } = numeri.value
  if (rzOhm && xcOhm) elenco.push(...incoerenze({ ...esame.value, ...numeri.value, rzOhm, xcOhm }))
  return elenco
})

// --- File di un'altra persona ---
const altraPersona = computed(() => {
  const p = props.paziente
  if (!file.value || !p?.nome.trim() || !p.cognome.trim() || !p.dataNascita) return null
  return stessaPersona(file.value.persona, { ...p, dataNascita: p.dataNascita }) ? null : { file: descrivi(file.value.persona), paziente: descrivi(p) }
})
function descrivi(p: { nome: string; cognome: string; dataNascita: string | null }): string {
  const nome = `${p.nome} ${p.cognome}`.trim() || 'una persona senza nome'
  return p.dataNascita ? `${nome}, nascita ${dataLeggibile(p.dataNascita)}` : nome
}

const personaAperta = ref(false)
let confermata = ''
let rispondi: ((salva: boolean) => void) | null = null

/** Da chiamare prima di salvare: `false` se il file sembra di un'altra persona e si vuole controllare. */
function confermaPersona(): Promise<boolean> {
  const chiave = presente.value && altraPersona.value ? JSON.stringify(altraPersona.value) : ''
  if (!chiave || chiave === confermata) return Promise.resolve(true)
  rispondi?.(false)
  personaAperta.value = true
  return new Promise((resolve) => {
    rispondi = (salva) => {
      rispondi = null
      if (salva) confermata = chiave
      else aperto.value = 'bia'
      resolve(salva)
    }
  })
}
// La finestra si chiude prima che arrivi il clic su «Salva comunque»: si aspetta di sapere se c'è stato.
function onPersonaAperta(aperta: boolean) {
  personaAperta.value = aperta
  if (!aperta) void nextTick(() => rispondi?.(false))
}

// --- Per il form della visita ---
function valida(): boolean {
  if (!presente.value) return true
  tentato.value = true
  const valida = CAMPI.every((c) => !erroreDi(c))
  if (!valida) aperto.value = 'bia'
  return valida
}

function ottieniDati(): Bia | undefined {
  if (!presente.value) return undefined
  const { dataEsame, pesoEsameKg, altezzaEsameCm } = esame.value
  return {
    origine: origine.value,
    dataEsame: esameFuturo.value ? null : dataEsame,
    pesoEsameKg,
    altezzaEsameCm,
    ...(numeri.value as Pick<Bia, Campo>),
  }
}

const valorizzato = () => presente.value
const firma = () => JSON.stringify([presente.value, presente.value && [origine.value, esame.value, valori]])
const firmaIniziale = firma()
const modificato = () => firma() !== firmaIniziale

defineExpose({ valida, ottieniDati, valorizzato, modificato, confermaPersona })

const sottotitolo = computed(() => {
  if (!presente.value) return 'Dal CSV di BodyGram o inserita a mano'
  if (origine.value === 'MANUALE') return 'Valori inseriti a mano'
  return esame.value.dataEsame ? `Esame BodyGram ${conArticolo('del', dataLeggibile(esame.value.dataEsame))}` : 'Esame BodyGram'
})
</script>

<!-- Testi in <div> e non in <p>: AccordionContent dà mb-4 ai <p> che non sono ultimi, sommato al gap. -->
<template>
  <Accordion v-model="aperto" type="single" collapsible>
    <AccordionItem value="bia" class="border-t border-(--div)">
      <AccordionTrigger class="group items-center px-1 py-4 hover:no-underline">
        <div class="flex items-center gap-3">
          <div class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-(--mint) text-(--green-d)">
            <Activity :size="18" />
          </div>

          <div class="flex flex-col items-start text-left">
            <span class="text-sm font-bold text-(--fg)">Bioimpedenziometria (BIA)</span>
            <span class="mt-0.5 text-xs text-(--fg3)">{{ sottotitolo }}</span>
          </div>
        </div>
      </AccordionTrigger>
      <AccordionContent>
        <!-- Si può trascinare su tutta la sezione, anche per sostituire un file già caricato. -->
        <div
          data-test="bia-zona"
          class="flex flex-col gap-4 px-1 pt-1 pb-5 @min-[32rem]:pl-13"
          @dragover.prevent="trascinando = true"
          @dragleave="onDragLeave"
          @drop.prevent="onDrop"
        >
          <input ref="inputFile" type="file" accept=".csv,text/csv" class="hidden" aria-label="CSV della BIA" @change="onScelta" />

          <div
            v-if="!compilata"
            ref="area"
            tabindex="-1"
            class="flex flex-col items-center gap-3 rounded-xl border border-dashed px-4 py-6 text-center transition-colors outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
            :class="trascinando ? 'border-(--green) bg-(--mint)' : erroreFile ? 'border-(--danger)/40 bg-(--soft)' : 'border-(--bd2) bg-(--soft)'"
          >
            <!-- Accanto alla via d'uscita: scegliere un altro file o scrivere i valori a mano. -->
            <div v-if="erroreFile" data-test="bia-errore" role="alert" class="max-w-md text-sm font-medium text-(--danger)">{{ erroreFile }}</div>
            <div v-else class="text-sm text-(--fg2)">Trascina qui il CSV esportato da BodyGram</div>
            <div class="flex flex-wrap justify-center gap-2">
              <Button type="button" variant="outline" @click="inputFile?.click()"><Upload /> Scegli il CSV</Button>
              <Button type="button" variant="ghost-primary" @click="inserisciAMano"><PencilLine /> Inserisci a mano</Button>
            </div>
          </div>

          <div v-if="erroreFile && compilata" data-test="bia-errore" role="alert" class="text-sm font-medium text-(--danger)">{{ erroreFile }}</div>

          <template v-if="compilata">
            <div
              ref="riepilogo"
              tabindex="-1"
              data-test="bia-compilata"
              class="flex flex-wrap items-center gap-x-4 gap-y-3 rounded-xl border px-3 py-2.5 transition-colors outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
              :class="trascinando ? 'border-(--green) bg-(--mint)' : 'border-(--bd) bg-(--soft)'"
            >
              <div class="flex min-w-0 flex-1 basis-52 items-center gap-2.5">
                <component :is="origine === 'CSV' ? FileSpreadsheet : PencilLine" :size="18" class="shrink-0 text-(--green-d)" aria-hidden="true" />
                <div class="min-w-0">
                  <div class="truncate text-sm font-medium text-(--fg)" :title="file?.nome">{{ file?.nome ?? sottotitolo }}</div>
                  <div v-if="file" class="text-xs text-(--fg3)">{{ file.esami.length === 1 ? sottotitolo : `${file.esami.length} esami nel file` }}</div>
                </div>
              </div>

              <div v-if="file && file.esami.length > 1" class="flex min-w-0 items-center gap-2">
                <Label for="bia-esame" class="text-[13px] font-medium text-(--fg2)">Esame</Label>
                <Select :model-value="String(file.scelto)" @update:model-value="onEsameCambiato">
                  <SelectTrigger id="bia-esame" class="min-w-0"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    <SelectItem v-for="(e, i) in file.esami" :key="i" :value="String(i)">
                      {{ dataLeggibile(e.data) }}{{ e.ora && `, ore ${e.ora}` }}
                    </SelectItem>
                  </SelectContent>
                </Select>
              </div>

              <div class="-mx-1 flex items-center gap-1">
                <Button type="button" variant="ghost-primary" size="sm" @click="inputFile?.click()"><Upload /> {{ file ? 'Cambia file' : 'Carica un CSV' }}</Button>
                <Button type="button" variant="rimuovi" size="sm" @click="togli"><X /> Togli</Button>
              </div>
            </div>

            <div v-if="altraPersona" data-test="bia-altra-persona" role="alert" class="flex gap-2.5 rounded-xl border border-(--danger)/40 px-3 py-2.5 text-sm text-(--fg)">
              <TriangleAlert :size="18" class="mt-px shrink-0 text-(--danger)" aria-hidden="true" />
              <div>
                <div class="font-semibold text-(--danger)">Il file sembra di un’altra persona</div>
                <div class="mt-0.5">Nel file: {{ altraPersona.file }}.</div>
                <div>In questa pagina: {{ altraPersona.paziente }}.</div>
              </div>
            </div>

            <div v-if="avvisi.length" data-test="bia-avvisi" role="status" class="rounded-xl bg-(--warn-bg) px-3 py-2.5 text-sm text-(--warn-fg)">
              <div class="font-semibold">Da controllare, puoi salvare lo stesso</div>
              <ul class="mt-1 list-disc space-y-0.5 pl-4.5">
                <li v-for="avviso in avvisi" :key="avviso">{{ avviso }}</li>
              </ul>
            </div>

            <fieldset v-for="gruppo in GRUPPI" :key="gruppo.titolo" class="mt-3 min-w-0">
              <legend class="text-sm font-bold text-(--fg)">{{ gruppo.titolo }}</legend>
              <div v-if="gruppo.nota" class="mt-0.5 text-xs text-(--fg3)">{{ gruppo.nota }}</div>
              <div class="mt-3 grid items-start gap-5 @min-[32rem]:grid-cols-2 @min-[52rem]:grid-cols-3">
                <div v-for="c in gruppo.campi" :key="c.campo" class="flex min-w-0 flex-col gap-1.5">
                  <Label :for="`bia-${c.campo}`" class="text-[13px] font-medium text-(--fg2)">
                    {{ c.etichetta }} ({{ c.unita }}){{ OBBLIGATORI[c.campo] ? '*' : '' }}
                  </Label>
                  <Input
                    :id="`bia-${c.campo}`"
                    type="text"
                    inputmode="decimal"
                    autocomplete="off"
                    class="tabular-nums"
                    :placeholder="`Es. ${c.esempio}`"
                    :model-value="valori[c.campo]"
                    :aria-invalid="!!errori[c.campo]"
                    :aria-describedby="errori[c.campo] ? `bia-errore-${c.campo}` : undefined"
                    @update:model-value="onInput(c.campo, $event)"
                    @blur="onUscita(c.campo)"
                  />
                  <div v-if="errori[c.campo]" :id="`bia-errore-${c.campo}`" class="text-xs font-medium text-(--danger)">{{ errori[c.campo] }}</div>
                </div>
              </div>
            </fieldset>

            <div v-if="file" class="text-xs text-(--fg3)">Con la visita si salvano questi valori, non il file.</div>
          </template>
        </div>
      </AccordionContent>
    </AccordionItem>
  </Accordion>

  <AlertDialog v-model:open="confermaAperta">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>{{ inSospeso?.tipo === 'togliere' ? 'Togliere la BIA?' : 'Sostituire i valori?' }}</AlertDialogTitle>
        <AlertDialogDescription>
          {{ inSospeso?.tipo === 'togliere' ? 'I valori scritti a mano andranno persi.' : 'I valori scritti a mano verranno sostituiti da quelli dell’esame scelto.' }}
        </AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel>Tieni i miei valori</AlertDialogCancel>
        <AlertDialogAction @click="inSospeso?.esegui()">{{ inSospeso?.tipo === 'togliere' ? 'Togli' : 'Sostituisci' }}</AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>

  <AlertDialog :open="personaAperta" @update:open="onPersonaAperta">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>Il file è di un’altra persona?</AlertDialogTitle>
        <AlertDialogDescription>
          Nel CSV della BIA c’è {{ altraPersona?.file }}. Stai salvando la visita di {{ altraPersona?.paziente }}.
        </AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel>Controlla</AlertDialogCancel>
        <AlertDialogAction @click="rispondi?.(true)">Salva comunque</AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
