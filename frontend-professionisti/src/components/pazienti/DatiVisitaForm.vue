<script setup lang="ts">
import { LIMITI_CAMPI } from '@/config/limitiCampi'
import ContatoreCaratteri from '@/components/form/ContatoreCaratteri.vue'
import { computed, nextTick, ref, type Ref } from 'vue'
import type { AcceptableValue } from 'reka-ui'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Checkbox } from '@/components/ui/checkbox'
import { Textarea } from '@/components/ui/textarea'
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { DatePicker } from '@/components/ui/date-picker'
import { Ruler, ScissorsLineDashed } from '@lucide/vue'
import type { CreaVisitaRequest, Visita } from '@/api/pazienti'
import { oggiIso } from '@/utils/agenda'
import { calcolaBmi, formattaNumero } from '@/utils/visita'
import PlicometriaForm from './PlicometriaForm.vue'
import BiaCaricamento from './BiaCaricamento.vue'

import {
  numeroItaliano,
  numeroItalianoOpzionale,
  filtraSoloCifre,
  filtraDecimaleItaliano,
  erroreAltezza,
  erroreDataVisita,
  errorePeso,
  erroreCirconferenza,
} from '@/utils/validators'

const props = defineProps<{
  sesso: string
  datiIniziali?: Visita | null
  /** Data di un appuntamento passato da concludere; senza, la visita è di oggi. */
  dataSuggerita?: string
  altezzaSuggeritaCm?: number | null
  obiettivoSuggerito?: Visita['obiettivo'] | null
  parteDominanteSuggerita?: Visita['parteDominante']
  /** Per riconoscere il file BIA di un'altra persona. */
  paziente?: { nome: string; cognome: string; dataNascita: string | null }
}>()

function valoreIniziale(valore: number | null | undefined): string {
  return valore !== null && valore !== undefined ? formattaNumero(valore, 2) : ''
}

const dataVisita = ref(props.datiIniziali?.dataVisita ?? props.dataSuggerita ?? oggiIso())
const dataVisitaIniziale = dataVisita.value
const altezzaCm = ref(
  props.datiIniziali
    ? String(props.datiIniziali.altezzaCm)
    : props.altezzaSuggeritaCm != null
      ? String(props.altezzaSuggeritaCm)
      : '',
)
const pesoKg = ref(valoreIniziale(props.datiIniziali?.pesoKg))
const circonferenzaVita = ref(valoreIniziale(props.datiIniziali?.circonferenze.vitaCm))
const circonferenzaFianchi = ref(valoreIniziale(props.datiIniziali?.circonferenze.fianchiCm))
const circonferenzaAddome = ref(valoreIniziale(props.datiIniziali?.circonferenze.addomeCm))
const circonferenzaBraccioRilassato = ref(valoreIniziale(props.datiIniziali?.circonferenze.braccioRilassatoCm))
const circonferenzaCoscia = ref(valoreIniziale(props.datiIniziali?.circonferenze.cosciaCm))
const circonferenzaPolpaccio = ref(valoreIniziale(props.datiIniziali?.circonferenze.polpaccioCm))
const circonferenzaTorace = ref(valoreIniziale(props.datiIniziali?.circonferenze.toraceCm))
const circonferenzaBraccioContratto = ref(valoreIniziale(props.datiIniziali?.circonferenze.braccioContrattoCm))
const circonferenzaBraccioRilassatoDominante = ref(valoreIniziale(props.datiIniziali?.circonferenze.braccioRilassatoDominanteCm))
const circonferenzaBraccioContrattoDominante = ref(valoreIniziale(props.datiIniziali?.circonferenze.braccioContrattoDominanteCm))
const circonferenzaCosciaDominante = ref(valoreIniziale(props.datiIniziali?.circonferenze.cosciaDominanteCm))
const circonferenzaPolpaccioDominante = ref(valoreIniziale(props.datiIniziali?.circonferenze.polpaccioDominanteCm))

// La parte dominante si precompila dall'ultima visita (o dalla visita in modifica); altrimenti resta vuota.
const parteDominanteIniziale: '' | 'DESTRA' | 'SINISTRA' =
  (props.datiIniziali ? props.datiIniziali.parteDominante : props.parteDominanteSuggerita) ?? ''
const parteDominante = ref<'' | 'DESTRA' | 'SINISTRA'>(parteDominanteIniziale)
// Le misure sulla parte dominante sono facoltative: il blocco compare solo se il professionista lo chiede.
const conParteDominante = ref(
  [
    circonferenzaBraccioRilassatoDominante.value,
    circonferenzaBraccioContrattoDominante.value,
    circonferenzaCosciaDominante.value,
    circonferenzaPolpaccioDominante.value,
  ].some((v) => v !== ''),
)
const note = ref(props.datiIniziali?.note ?? '')
const obiettivo = ref<Visita['obiettivo']>(
  props.datiIniziali?.obiettivo ?? props.obiettivoSuggerito ?? 'MANTENIMENTO',
)

const VALORE_SELEZIONA = '__seleziona__'

function onParteDominanteChange(valore: AcceptableValue) {
  parteDominante.value = valore === VALORE_SELEZIONA ? '' : (valore as 'DESTRA' | 'SINISTRA')
}

function onConParteDominanteChange(valore: boolean | 'indeterminate') {
  conParteDominante.value = valore === true
  if (valore !== true) {
    circonferenzaBraccioRilassatoDominante.value = ''
    circonferenzaBraccioContrattoDominante.value = ''
    circonferenzaCosciaDominante.value = ''
    circonferenzaPolpaccioDominante.value = ''
  }
}

function onObiettivoChange(valore: AcceptableValue) {
  obiettivo.value = valore as typeof obiettivo.value
}

const errori = ref<Record<string, string>>({})
const accordionAperto = ref('')
const accordionPlicometriaAperto = ref('')
const plicometriaForm = ref<InstanceType<typeof PlicometriaForm>>()
const biaForm = ref<InstanceType<typeof BiaCaricamento>>()

// --- GESTIONE FILTRI SU INPUT (LOGICA VUE UI) ---
const MARCATORE_INVISIBILE = '​'

function pulisciErroreSeCorretto(chiave: string, valida: (valore: string) => string | undefined, valore: string) {
  if (errori.value[chiave] && !valida(valore)) {
    const nuovi = { ...errori.value }
    delete nuovi[chiave]
    errori.value = nuovi
  }
}

function conFiltro(
  rif: Ref<string>,
  filtro: (valore: string) => string,
  chiave?: string,
  valida?: (valore: string) => string | undefined,
) {
  return async (valore: string | number) => {
    // Un meno incollato resta visibile e blocca: toglierlo cambierebbe il valore di nascosto.
    const negativo = String(valore).trim().startsWith('-')
    const filtrato = `${negativo ? '-' : ''}${filtro(String(valore))}`
    if (filtrato === rif.value) {
      rif.value = `${filtrato}${MARCATORE_INVISIBILE}`
      await nextTick()
    }
    rif.value = filtrato
    if (chiave && valida) {
      if (negativo) errori.value = { ...errori.value, [chiave]: valida(filtrato) ?? 'Inserisci un numero positivo.' }
      else pulisciErroreSeCorretto(chiave, valida, filtrato)
    }
  }
}

function onDataVisitaChange(valore: string) {
  dataVisita.value = valore
  pulisciErroreSeCorretto('dataVisita', (v) => erroreDataVisita(v, oggiIso()), valore)
}
const onAltezzaInput = conFiltro(altezzaCm, (v) => filtraSoloCifre(v, 3), 'altezzaCm', erroreAltezza)
const onPesoInput = conFiltro(pesoKg, filtraDecimaleItaliano, 'pesoKg', errorePeso)

// --- BIA ---
const misureVisita = computed(() => ({
  dataVisita: dataVisita.value,
  altezzaCm: erroreAltezza(altezzaCm.value) ? null : numeroItaliano(altezzaCm.value),
  pesoKg: errorePeso(pesoKg.value) ? null : numeroItaliano(pesoKg.value),
}))
// Peso e altezza messi dall'esame: finché nessuno li tocca, o se sono vuoti, seguono l'esame scelto, altrimenti restano come sono.
let pesoDaBia = ''
let altezzaDaBia = ''
function onMisureBia(misure: { pesoKg?: number; altezzaCm?: number }) {
  if (!pesoKg.value || pesoKg.value === pesoDaBia) {
    pesoKg.value = pesoDaBia = valoreIniziale(misure.pesoKg)
    pulisciErroreSeCorretto('pesoKg', errorePeso, pesoKg.value)
  }
  if (!altezzaCm.value || altezzaCm.value === altezzaDaBia) {
    altezzaCm.value = altezzaDaBia = misure.altezzaCm ? String(Math.round(misure.altezzaCm)) : ''
    pulisciErroreSeCorretto('altezzaCm', erroreAltezza, altezzaCm.value)
  }
}

// --- BMI (calcolato live da altezza e peso) ---
const bmi = computed(() => {
  if (erroreAltezza(altezzaCm.value) || errorePeso(pesoKg.value)) return null
  return calcolaBmi(numeroItaliano(altezzaCm.value), numeroItaliano(pesoKg.value))
})

const creaHandlerCirconferenza = (rif: Ref<string>, chiave: string) =>
  conFiltro(rif, filtraDecimaleItaliano, chiave, erroreCirconferenza)

const onCirconferenzaVitaInput = creaHandlerCirconferenza(circonferenzaVita, 'circonferenzaVita')
const onCirconferenzaFianchiInput = creaHandlerCirconferenza(circonferenzaFianchi, 'circonferenzaFianchi')
const onCirconferenzaAddomeInput = creaHandlerCirconferenza(circonferenzaAddome, 'circonferenzaAddome')
const onCirconferenzaBraccioRilassatoInput = creaHandlerCirconferenza(circonferenzaBraccioRilassato, 'circonferenzaBraccioRilassato')
const onCirconferenzaCosciaInput = creaHandlerCirconferenza(circonferenzaCoscia, 'circonferenzaCoscia')
const onCirconferenzaPolpaccioInput = creaHandlerCirconferenza(circonferenzaPolpaccio, 'circonferenzaPolpaccio')
const onCirconferenzaToraceInput = creaHandlerCirconferenza(circonferenzaTorace, 'circonferenzaTorace')
const onCirconferenzaBraccioContrattoInput = creaHandlerCirconferenza(circonferenzaBraccioContratto, 'circonferenzaBraccioContratto')
const onCirconferenzaBraccioRilassatoDominanteInput = creaHandlerCirconferenza(circonferenzaBraccioRilassatoDominante, 'circonferenzaBraccioRilassatoDominante')
const onCirconferenzaBraccioContrattoDominanteInput = creaHandlerCirconferenza(circonferenzaBraccioContrattoDominante, 'circonferenzaBraccioContrattoDominante')
const onCirconferenzaCosciaDominanteInput = creaHandlerCirconferenza(circonferenzaCosciaDominante, 'circonferenzaCosciaDominante')
const onCirconferenzaPolpaccioDominanteInput = creaHandlerCirconferenza(circonferenzaPolpaccioDominante, 'circonferenzaPolpaccioDominante')

// --- VALIDAZIONE ---
function valida(): boolean {
  const nuoviErrori: Record<string, string> = {}

  const assegna = (chiave: string, messaggio: string | undefined) => {
    if (messaggio) nuoviErrori[chiave] = messaggio
  }

  // Il calendario non la lascia scegliere: qui una visita futura registrata prima del blocco.
  assegna('dataVisita', erroreDataVisita(dataVisita.value, oggiIso()))
  assegna('altezzaCm', erroreAltezza(altezzaCm.value))
  assegna('pesoKg', errorePeso(pesoKg.value))

  const circonferenze: Array<[string, string]> = [
    ['circonferenzaVita', circonferenzaVita.value],
    ['circonferenzaFianchi', circonferenzaFianchi.value],
    ['circonferenzaAddome', circonferenzaAddome.value],
    ['circonferenzaBraccioRilassato', circonferenzaBraccioRilassato.value],
    ['circonferenzaCoscia', circonferenzaCoscia.value],
    ['circonferenzaPolpaccio', circonferenzaPolpaccio.value],
    ['circonferenzaTorace', circonferenzaTorace.value],
    ['circonferenzaBraccioContratto', circonferenzaBraccioContratto.value],
    ['circonferenzaBraccioRilassatoDominante', circonferenzaBraccioRilassatoDominante.value],
    ['circonferenzaBraccioContrattoDominante', circonferenzaBraccioContrattoDominante.value],
    ['circonferenzaCosciaDominante', circonferenzaCosciaDominante.value],
    ['circonferenzaPolpaccioDominante', circonferenzaPolpaccioDominante.value],
  ]
  for (const [chiave, valore] of circonferenze) {
    assegna(chiave, erroreCirconferenza(valore))
  }

  errori.value = nuoviErrori

  if (circonferenze.some(([chiave]) => nuoviErrori[chiave])) {
    accordionAperto.value = 'circonferenze'
  }

  const plicometriaValida = plicometriaForm.value?.valida() ?? true
  if (!plicometriaValida) {
    accordionPlicometriaAperto.value = 'plicometria'
  }

  const biaValida = biaForm.value?.valida() ?? true

  return Object.keys(nuoviErrori).length === 0 && plicometriaValida && biaValida
}

function ottieniDati(): CreaVisitaRequest {
  return {
    dataVisita: dataVisita.value || undefined,
    altezzaCm: numeroItaliano(altezzaCm.value),
    pesoKg: numeroItaliano(pesoKg.value),
    circonferenzaVitaCm: numeroItalianoOpzionale(circonferenzaVita.value),
    circonferenzaFianchiCm: numeroItalianoOpzionale(circonferenzaFianchi.value),
    circonferenzaAddomeCm: numeroItalianoOpzionale(circonferenzaAddome.value),
    circonferenzaBraccioRilassatoCm: numeroItalianoOpzionale(circonferenzaBraccioRilassato.value),
    circonferenzaCosciaCm: numeroItalianoOpzionale(circonferenzaCoscia.value),
    circonferenzaPolpaccioCm: numeroItalianoOpzionale(circonferenzaPolpaccio.value),
    circonferenzaToraceCm: numeroItalianoOpzionale(circonferenzaTorace.value),
    circonferenzaBraccioContrattoCm: numeroItalianoOpzionale(circonferenzaBraccioContratto.value),
    parteDominante: parteDominante.value || undefined,
    circonferenzaBraccioRilassatoDominanteCm: numeroItalianoOpzionale(circonferenzaBraccioRilassatoDominante.value),
    circonferenzaBraccioContrattoDominanteCm: numeroItalianoOpzionale(circonferenzaBraccioContrattoDominante.value),
    circonferenzaCosciaDominanteCm: numeroItalianoOpzionale(circonferenzaCosciaDominante.value),
    circonferenzaPolpaccioDominanteCm: numeroItalianoOpzionale(circonferenzaPolpaccioDominante.value),
    note: note.value || undefined,
    obiettivo: obiettivo.value,
    plicometria: plicometriaForm.value?.ottieniDati(),
    bia: biaForm.value?.ottieniDati(),
  }
}

function valorizzato(): boolean {
  return (
    dataVisita.value !== dataVisitaIniziale ||
    altezzaCm.value !== '' ||
    pesoKg.value !== '' ||
    circonferenzaVita.value !== '' ||
    circonferenzaFianchi.value !== '' ||
    circonferenzaAddome.value !== '' ||
    circonferenzaBraccioRilassato.value !== '' ||
    circonferenzaCoscia.value !== '' ||
    circonferenzaPolpaccio.value !== '' ||
    circonferenzaTorace.value !== '' ||
    circonferenzaBraccioContratto.value !== '' ||
    parteDominante.value !== parteDominanteIniziale ||
    circonferenzaBraccioRilassatoDominante.value !== '' ||
    circonferenzaBraccioContrattoDominante.value !== '' ||
    circonferenzaCosciaDominante.value !== '' ||
    circonferenzaPolpaccioDominante.value !== '' ||
    note.value !== '' ||
    obiettivo.value !== 'MANTENIMENTO' ||
    (plicometriaForm.value?.valorizzato() ?? false) ||
    (biaForm.value?.valorizzato() ?? false)
  )
}

// Modificato rispetto ai valori con cui il form è stato creato (compresi i valori suggeriti dall'ultima visita):
// a differenza di valorizzato, che confronta con "vuoto", non scatta se l'utente non ha toccato nulla.
const firma = () => JSON.stringify([
  dataVisita.value, altezzaCm.value, pesoKg.value,
  circonferenzaVita.value, circonferenzaFianchi.value, circonferenzaAddome.value,
  circonferenzaBraccioRilassato.value, circonferenzaCoscia.value, circonferenzaPolpaccio.value,
  circonferenzaTorace.value, circonferenzaBraccioContratto.value,
  circonferenzaBraccioRilassatoDominante.value, circonferenzaBraccioContrattoDominante.value,
  circonferenzaCosciaDominante.value, circonferenzaPolpaccioDominante.value,
  parteDominante.value, conParteDominante.value, note.value, obiettivo.value,
])
const firmaIniziale = firma()
function modificato(): boolean {
  return firma() !== firmaIniziale || (plicometriaForm.value?.modificato() ?? false) || (biaForm.value?.modificato() ?? false)
}

defineExpose({
  valida,
  ottieniDati,
  valorizzato,
  modificato,
  /** `false` se il file della BIA sembra di un'altra persona e si vuole controllare prima di salvare. */
  confermaPersona: () => biaForm.value?.confermaPersona() ?? Promise.resolve(true),
  /** Data scelta nel form, reattiva: da questa dipende l'appuntamento da concludere. */
  dataVisita,
})
</script>

<template>
  <!-- Le colonne seguono la larghezza della scheda, non della finestra: accanto può esserci il riepilogo. -->
  <div class="@container">
    <h2 class="font-heading text-xl text-(--fg)">Dati della visita</h2>

    <div class="mt-5 grid grid-cols-2 items-start gap-5 @min-[32rem]:grid-cols-6 @min-[52rem]:grid-cols-[1.5fr_1.3fr_0.9fr_0.9fr_1.2fr]">
      <div class="col-span-2 flex min-w-0 flex-col gap-1.5 @min-[32rem]:col-span-3 @min-[52rem]:col-span-1">
        <Label for="obiettivo" class="text-[13px] font-medium text-(--fg2)">Obiettivo</Label>
        <Select :model-value="obiettivo" @update:model-value="onObiettivoChange">
          <SelectTrigger id="obiettivo" class="w-full">
            <SelectValue placeholder="Seleziona" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="DIMAGRIMENTO">Dimagrimento</SelectItem>
            <SelectItem value="AUMENTO_PESO">Aumento peso</SelectItem>
            <SelectItem value="IPERTROFIA">Ipertrofia</SelectItem>
            <SelectItem value="RICOMPOSIZIONE">Ricomposizione</SelectItem>
            <SelectItem value="MANTENIMENTO">Mantenimento</SelectItem>
            <SelectItem value="PREPARAZIONE_SPORTIVA">Preparazione sportiva</SelectItem>
            <SelectItem value="EDUCATIVO">Educativo</SelectItem>
            <SelectItem value="PATOLOGIA_CLINICA">Patologia clinica</SelectItem>
            <SelectItem value="GRAVIDANZA_ALLATTAMENTO">Gravidanza/Allattamento</SelectItem>
          </SelectContent>
        </Select>
      </div>

      <div class="col-span-2 flex min-w-0 flex-col gap-1.5 @min-[32rem]:col-span-3 @min-[52rem]:col-span-1">
        <Label for="data-visita" class="text-[13px] font-medium text-(--fg2)">Data visita</Label>
        <DatePicker
          id="data-visita" :model-value="dataVisita" :max="oggiIso()"
          :aria-invalid="!!errori.dataVisita" :aria-describedby="errori.dataVisita ? 'visita-errore-dataVisita' : undefined"
          @update:model-value="onDataVisitaChange"
        />
        <p v-if="errori.dataVisita" id="visita-errore-dataVisita" class="text-xs font-medium text-(--danger)">{{ errori.dataVisita }}</p>
      </div>

      <div class="flex min-w-0 flex-col gap-1.5 @min-[32rem]:col-span-2 @min-[52rem]:col-span-1">
        <Label for="altezza" class="text-[13px] font-medium text-(--fg2)">Altezza (cm)*</Label>
        <Input id="altezza" :model-value="altezzaCm" @update:model-value="onAltezzaInput" type="text" inputmode="numeric" :aria-invalid="!!errori.altezzaCm" :aria-describedby="errori.altezzaCm ? 'visita-errore-altezzaCm' : undefined" placeholder="Es. 178" />
        <p id="visita-errore-altezzaCm" v-if="errori.altezzaCm" class="text-xs font-medium text-(--danger)">{{ errori.altezzaCm }}</p>
      </div>

      <div class="flex min-w-0 flex-col gap-1.5 @min-[32rem]:col-span-2 @min-[52rem]:col-span-1">
        <Label for="peso" class="text-[13px] font-medium text-(--fg2)">Peso (kg)*</Label>
        <Input id="peso" :model-value="pesoKg" @update:model-value="onPesoInput" type="text" inputmode="decimal" :aria-invalid="!!errori.pesoKg" :aria-describedby="errori.pesoKg ? 'visita-errore-pesoKg' : undefined" placeholder="Es. 78,50" />
        <p id="visita-errore-pesoKg" v-if="errori.pesoKg" class="text-xs font-medium text-(--danger)">{{ errori.pesoKg }}</p>
      </div>

      <!-- Valore calcolato, non un campo: niente input disabilitato. Alto come i campi, così sta sulla loro riga. -->
      <div class="col-span-2 flex min-w-0 flex-col gap-1.5 @min-[52rem]:col-span-1">
        <span id="bmi-etichetta" class="text-[13px] font-medium text-(--fg2)">BMI</span>
        <div class="flex min-h-(--comando) items-center gap-2.5" aria-labelledby="bmi-etichetta" data-test="bmi-calcolato">
          <span class="font-heading text-2xl leading-none tabular-nums text-(--fg)">{{ bmi !== null ? formattaNumero(bmi, 1) : '—' }}</span>
          <span class="text-xs leading-tight text-(--fg3)">
            {{ bmi !== null ? 'calcolato da altezza e peso' : 'si calcola inserendo altezza e peso' }}
          </span>
        </div>
      </div>
    </div>

    <slot name="dopo-dati" />

    <div class="mt-5 flex flex-col gap-1.5">
      <Label for="note-visita" class="text-[13px] font-medium text-(--fg2)">Note</Label>
      <Textarea id="note-visita" v-model="note" placeholder="Note operative, piccoli obiettivi fino alla prossima visita..." :maxlength="LIMITI_CAMPI.noteVisita" />
      <ContatoreCaratteri :valore="note" :max="LIMITI_CAMPI.noteVisita" sempre />
    </div>

    <div class="mt-5">
      <BiaCaricamento
        ref="biaForm"
        :dati-iniziali="props.datiIniziali?.bia"
        :paziente="props.paziente"
        :visita="misureVisita"
        @misure="onMisureBia"
      />
    </div>

    <Accordion v-model="accordionPlicometriaAperto" type="single" collapsible>
      <AccordionItem value="plicometria" class="border-t border-(--div)">
        <AccordionTrigger class="group items-center px-1 py-4 hover:no-underline">
          <div class="flex items-center gap-3">
            <div class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-(--mint) text-(--green-d)">
              <ScissorsLineDashed :size="18" />
            </div>

            <div class="flex flex-col items-start">
              <span class="text-sm font-bold text-(--fg)">Plicometria</span>
              <span class="mt-0.5 text-xs text-(--fg3)">Stima massa grassa da pliche cutanee</span>
            </div>
          </div>
        </AccordionTrigger>
        <AccordionContent>
          <div class="px-1 pt-1 pb-5 @min-[32rem]:pl-13">
            <PlicometriaForm ref="plicometriaForm" :sesso="props.sesso" :dati-iniziali="props.datiIniziali?.plicometria" />
          </div>
        </AccordionContent>
      </AccordionItem>
    </Accordion>

    <Accordion v-model="accordionAperto" type="single" collapsible>
      <AccordionItem value="circonferenze" class="border-t border-(--div)">
        <AccordionTrigger class="group items-center px-1 py-4 hover:no-underline">
          <div class="flex items-center gap-3">
            <div class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-(--mint) text-(--green-d)">
              <Ruler :size="18" />
            </div>

            <div class="flex flex-col items-start">
              <span class="text-sm font-bold text-(--fg)">Circonferenze</span>
              <span class="mt-0.5 text-xs text-(--fg3)">Misure corporee in cm</span>
            </div>
          </div>
        </AccordionTrigger>
        <AccordionContent>
          <div class="grid gap-5 px-1 pt-1 pb-5 @min-[32rem]:grid-cols-2 @min-[32rem]:pl-13 @min-[52rem]:grid-cols-4">
            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-vita" class="text-[13px] font-medium text-(--fg2)">Circonferenza vita</Label>
              <Input id="circonferenza-vita" :model-value="circonferenzaVita" @update:model-value="onCirconferenzaVitaInput" type="text" placeholder="Es. 72,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaVita" :aria-describedby="errori.circonferenzaVita ? 'visita-errore-circonferenzaVita' : undefined" />
              <p id="visita-errore-circonferenzaVita" v-if="errori.circonferenzaVita" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaVita }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-fianchi" class="text-[13px] font-medium text-(--fg2)">Circonferenza fianchi</Label>
              <Input id="circonferenza-fianchi" :model-value="circonferenzaFianchi" @update:model-value="onCirconferenzaFianchiInput" type="text" placeholder="Es. 96,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaFianchi" :aria-describedby="errori.circonferenzaFianchi ? 'visita-errore-circonferenzaFianchi' : undefined" />
              <p id="visita-errore-circonferenzaFianchi" v-if="errori.circonferenzaFianchi" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaFianchi }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-addome" class="text-[13px] font-medium text-(--fg2)">Circonferenza addome</Label>
              <Input id="circonferenza-addome" :model-value="circonferenzaAddome" @update:model-value="onCirconferenzaAddomeInput" type="text" placeholder="Es. 80,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaAddome" :aria-describedby="errori.circonferenzaAddome ? 'visita-errore-circonferenzaAddome' : undefined" />
              <p id="visita-errore-circonferenzaAddome" v-if="errori.circonferenzaAddome" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaAddome }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-torace" class="text-[13px] font-medium text-(--fg2)">Circonferenza torace</Label>
              <Input id="circonferenza-torace" :model-value="circonferenzaTorace" @update:model-value="onCirconferenzaToraceInput" type="text" placeholder="Es. 92,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaTorace" :aria-describedby="errori.circonferenzaTorace ? 'visita-errore-circonferenzaTorace' : undefined" />
              <p id="visita-errore-circonferenzaTorace" v-if="errori.circonferenzaTorace" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaTorace }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="parte-dominante" class="text-[13px] font-medium text-(--fg2)">Parte dominante</Label>
              <Select :model-value="parteDominante || VALORE_SELEZIONA" @update:model-value="onParteDominanteChange">
                <SelectTrigger id="parte-dominante" class="w-full">
                  <SelectValue placeholder="Seleziona" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem :value="VALORE_SELEZIONA">Seleziona</SelectItem>
                  <SelectItem value="DESTRA">Destra</SelectItem>
                  <SelectItem value="SINISTRA">Sinistra</SelectItem>
                </SelectContent>
              </Select>
            </div>

            <h3 class="text-sm font-bold text-(--fg) col-span-full">Parte non dominante</h3>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-braccio-rilassato" class="text-[13px] font-medium text-(--fg2)">Braccio rilassato</Label>
              <Input id="circonferenza-braccio-rilassato" :model-value="circonferenzaBraccioRilassato" @update:model-value="onCirconferenzaBraccioRilassatoInput" type="text" placeholder="Es. 28,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaBraccioRilassato" :aria-describedby="errori.circonferenzaBraccioRilassato ? 'visita-errore-circonferenzaBraccioRilassato' : undefined" />
              <p id="visita-errore-circonferenzaBraccioRilassato" v-if="errori.circonferenzaBraccioRilassato" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaBraccioRilassato }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-braccio-contratto" class="text-[13px] font-medium text-(--fg2)">Braccio contratto</Label>
              <Input id="circonferenza-braccio-contratto" :model-value="circonferenzaBraccioContratto" @update:model-value="onCirconferenzaBraccioContrattoInput" type="text" placeholder="Es. 30,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaBraccioContratto" :aria-describedby="errori.circonferenzaBraccioContratto ? 'visita-errore-circonferenzaBraccioContratto' : undefined" />
              <p id="visita-errore-circonferenzaBraccioContratto" v-if="errori.circonferenzaBraccioContratto" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaBraccioContratto }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-coscia" class="text-[13px] font-medium text-(--fg2)">Circonferenza coscia</Label>
              <Input id="circonferenza-coscia" :model-value="circonferenzaCoscia" @update:model-value="onCirconferenzaCosciaInput" type="text" placeholder="Es. 54,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaCoscia" :aria-describedby="errori.circonferenzaCoscia ? 'visita-errore-circonferenzaCoscia' : undefined" />
              <p id="visita-errore-circonferenzaCoscia" v-if="errori.circonferenzaCoscia" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaCoscia }}</p>
            </div>

            <div class="flex flex-col gap-1.5">
              <Label for="circonferenza-polpaccio" class="text-[13px] font-medium text-(--fg2)">Circonferenza polpaccio</Label>
              <Input id="circonferenza-polpaccio" :model-value="circonferenzaPolpaccio" @update:model-value="onCirconferenzaPolpaccioInput" type="text" placeholder="Es. 36,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaPolpaccio" :aria-describedby="errori.circonferenzaPolpaccio ? 'visita-errore-circonferenzaPolpaccio' : undefined" />
              <p id="visita-errore-circonferenzaPolpaccio" v-if="errori.circonferenzaPolpaccio" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaPolpaccio }}</p>
            </div>

            <label class="flex items-center gap-2 text-sm text-(--fg2) col-span-full">
              <Checkbox id="con-parte-dominante" :model-value="conParteDominante" @update:model-value="onConParteDominanteChange" />
              Aggiungi anche le circonferenze della parte dominante
            </label>

            <template v-if="conParteDominante">
              <h3 class="text-sm font-bold text-(--fg) col-span-full">Parte dominante</h3>

              <div class="flex flex-col gap-1.5">
                <Label for="circonferenza-braccio-rilassato-dominante" class="text-[13px] font-medium text-(--fg2)">Braccio rilassato</Label>
                <Input id="circonferenza-braccio-rilassato-dominante" :model-value="circonferenzaBraccioRilassatoDominante" @update:model-value="onCirconferenzaBraccioRilassatoDominanteInput" type="text" placeholder="Es. 28,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaBraccioRilassatoDominante" :aria-describedby="errori.circonferenzaBraccioRilassatoDominante ? 'visita-errore-circonferenzaBraccioRilassatoDominante' : undefined" />
                <p id="visita-errore-circonferenzaBraccioRilassatoDominante" v-if="errori.circonferenzaBraccioRilassatoDominante" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaBraccioRilassatoDominante }}</p>
              </div>

              <div class="flex flex-col gap-1.5">
                <Label for="circonferenza-braccio-contratto-dominante" class="text-[13px] font-medium text-(--fg2)">Braccio contratto</Label>
                <Input id="circonferenza-braccio-contratto-dominante" :model-value="circonferenzaBraccioContrattoDominante" @update:model-value="onCirconferenzaBraccioContrattoDominanteInput" type="text" placeholder="Es. 30,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaBraccioContrattoDominante" :aria-describedby="errori.circonferenzaBraccioContrattoDominante ? 'visita-errore-circonferenzaBraccioContrattoDominante' : undefined" />
                <p id="visita-errore-circonferenzaBraccioContrattoDominante" v-if="errori.circonferenzaBraccioContrattoDominante" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaBraccioContrattoDominante }}</p>
              </div>

              <div class="flex flex-col gap-1.5">
                <Label for="circonferenza-coscia-dominante" class="text-[13px] font-medium text-(--fg2)">Circonferenza coscia</Label>
                <Input id="circonferenza-coscia-dominante" :model-value="circonferenzaCosciaDominante" @update:model-value="onCirconferenzaCosciaDominanteInput" type="text" placeholder="Es. 54,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaCosciaDominante" :aria-describedby="errori.circonferenzaCosciaDominante ? 'visita-errore-circonferenzaCosciaDominante' : undefined" />
                <p id="visita-errore-circonferenzaCosciaDominante" v-if="errori.circonferenzaCosciaDominante" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaCosciaDominante }}</p>
              </div>

              <div class="flex flex-col gap-1.5">
                <Label for="circonferenza-polpaccio-dominante" class="text-[13px] font-medium text-(--fg2)">Circonferenza polpaccio</Label>
                <Input id="circonferenza-polpaccio-dominante" :model-value="circonferenzaPolpaccioDominante" @update:model-value="onCirconferenzaPolpaccioDominanteInput" type="text" placeholder="Es. 36,0" inputmode="decimal" :aria-invalid="!!errori.circonferenzaPolpaccioDominante" :aria-describedby="errori.circonferenzaPolpaccioDominante ? 'visita-errore-circonferenzaPolpaccioDominante' : undefined" />
                <p id="visita-errore-circonferenzaPolpaccioDominante" v-if="errori.circonferenzaPolpaccioDominante" class="text-xs font-medium text-(--danger)">{{ errori.circonferenzaPolpaccioDominante }}</p>
              </div>
            </template>
          </div>
        </AccordionContent>
      </AccordionItem>
    </Accordion>
  </div>
</template>
