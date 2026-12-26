<script setup lang="ts">
import { computed, nextTick, ref, watch, type HTMLAttributes } from 'vue'
import { DateFormatter, getLocalTimeZone, parseDate, type DateValue } from '@internationalized/date'
import { Calendar as CalendarIcon } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import { Calendar } from '@/components/ui/calendar'
import { Input } from '@/components/ui/input'
import { Popover, PopoverAnchor, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import { cn } from '@/lib/utils'
import { formattaDataItalianaConMese } from '@/utils/data'

defineOptions({ inheritAttrs: false })

const props = withDefaults(defineProps<{
  modelValue?: string
  placeholder?: string
  id?: string
  class?: HTMLAttributes['class']
  /** Se true la data si può anche scrivere (gg/mm/aaaa); il calendario resta disponibile dall'icona. */
  digitabile?: boolean
  /** Date selezionabili (ISO `AAAA-MM-GG`, estremi inclusi): fuori da questo intervallo il calendario le disabilita. */
  min?: string
  max?: string
}>(), {
  modelValue: '',
  placeholder: 'Seleziona una data',
  digitabile: false,
})

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  /**
   * Solo in modalità digitabile: è il momento di mostrare o aggiornare l'errore del campo. Scatta quando la data è
   * completa ma non valida, quando si esce lasciandola a metà e quando si svuota un testo non valido; mai mentre si
   * sta ancora scrivendo.
   */
  (e: 'controlla'): void
}>()

/**
 * Solo in modalità digitabile: vero quando nel campo c'è del testo che non è una data valida (incompleta,
 * inesistente come 31/02, o fuori da min/max). Il modello resta vuoto, e senza questo il form segnalerebbe
 * "obbligatoria" su un campo visibilmente compilato (bug 08 del collaudo).
 */
const nonValido = defineModel<boolean>('nonValido', { default: false })

const formatter = new DateFormatter('it-IT', { dateStyle: 'long' })

const valore = computed<DateValue | undefined>({
  get: () => (props.modelValue ? parseDate(props.modelValue) : undefined),
  // Selezionare una data nel calendario chiude il popover: nessun secondo click per confermare.
  set: (data) => {
    emit('update:modelValue', data ? data.toString() : '')
    sceltaDalCalendario = true
    aperto.value = false
  },
})

const valoreMin = computed<DateValue | undefined>(() => (props.min ? parseDate(props.min) : undefined))
const valoreMax = computed<DateValue | undefined>(() => (props.max ? parseDate(props.max) : undefined))

const aperto = ref(false)
const ancora = ref<HTMLElement | null>(null)
let sceltaDalCalendario = false

/** Nella modalità digitabile il focus resta sul campo: aprendo il calendario con un click si può continuare a scrivere. */
function evitaFocusSulCalendario(evento: Event) {
  if (props.digitabile) evento.preventDefault()
}

/** Un click sul campo (o sull'icona) mentre il calendario è aperto non lo chiude: lo gestisce già il campo stesso. */
function nonChiudereSulCampo(evento: Event & { detail?: { originalEvent?: Event } }) {
  const bersaglio = (evento.detail?.originalEvent?.target ?? evento.target) as Node | null
  if (props.digitabile && bersaglio && ancora.value?.contains(bersaglio)) evento.preventDefault()
}

/** Chiudendosi, il calendario porta il focus sulla sua icona solo dopo una scelta: se no resta dov'è chi scrive. */
function gestisciFocusAllaChiusura(evento: Event) {
  if (!props.digitabile) return
  evento.preventDefault()
  if (sceltaDalCalendario) ancora.value?.querySelector('button')?.focus()
  sceltaDalCalendario = false
}

/** Uscendo con Tab il calendario si chiude, altrimenti coprirebbe i campi successivi. */
function onUscita(evento: FocusEvent) {
  const nuovo = evento.relatedTarget as HTMLElement | null
  if (nuovo && !ancora.value?.contains(nuovo) && !nuovo.closest('[data-slot=popover-content]')) aperto.value = false
}

/** Un valore cambiato da fuori chiude il calendario; mentre si scrive resta aperto e il cursore non si sposta. */
watch(() => props.modelValue, () => {
  if (!inFocus.value) aperto.value = false
})

const testoVisualizzato = computed(() =>
  valore.value ? formatter.format(valore.value.toDate(getLocalTimeZone())) : props.placeholder,
)

// --- Modalità digitabile ---

/** Data ISO (`AAAA-MM-GG`) dal testo `gg/mm/aaaa`; stringa vuota se incompleto o inesistente (es. 31/02). */
function isoDaTesto(testo: string): string {
  const m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(testo)
  if (!m) return ''
  const [giorno, mese, anno] = [Number(m[1]), Number(m[2]), Number(m[3])]
  const controllo = new Date(Date.UTC(anno, mese - 1, giorno))
  const esiste = controllo.getUTCFullYear() === anno && controllo.getUTCMonth() === mese - 1 && controllo.getUTCDate() === giorno
  return esiste ? `${m[3]}-${m[2]}-${m[1]}` : ''
}

function testoDaIso(iso: string): string {
  const [anno, mese, giorno] = iso.split('-')
  return anno && mese && giorno ? `${giorno}/${mese}/${anno}` : ''
}

/** Come `isoDaTesto`, ma vuota anche fuori da min/max: una data non ammessa è come se fosse incompleta. */
function isoAmmessa(testo: string): string {
  const iso = isoDaTesto(testo)
  return (props.min && iso < props.min) || (props.max && iso > props.max) ? '' : iso
}

const dueCifre = (n: string) => n.padStart(2, '0')

/** Data intera con giorno o mese di una cifra (`1/3/1990`): `01/03/1990`. Altrimenti il testo com'è. */
function completaZeri(testo: string): string {
  const m = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(testo)
  return m ? `${dueCifre(m[1]!)}/${dueCifre(m[2]!)}/${m[3]}` : testo
}

/**
 * Inserisce da solo le barre (`12032026` diventa `12/03/2026`) e accetta anche quelle scritte a mano, o un punto,
 * un trattino o uno spazio: `1/3/1990` diventa `01/03/1990`.
 */
function formattaTesto(grezzo: string, precedente: string): string {
  const pulito = grezzo.replace(/[.\-\s]/g, '/').replace(/[^\d/]/g, '')
  // Data incollata intera (un solo carattere in più o in meno è invece una correzione in corso).
  if (Math.abs(pulito.length - precedente.length) !== 1 && completaZeri(pulito) !== pulito) return completaZeri(pulito)
  // Barra scritta dopo una sola cifra: la cifra è un giorno o un mese intero.
  const dopoBarra = /^(\d{2}\/)?(\d)\/$/.exec(pulito)
  if (dopoBarra && pulito.length > precedente.length) return `${dopoBarra[1] ?? ''}0${dopoBarra[2]}/`
  // Barre già al loro posto, anche correggendo una cifra in mezzo: il resto della data non si sposta.
  if (/^\d{0,2}\/\d{1,2}(\/\d{0,4})?$/.test(pulito) || /^\d{2}\/$/.test(pulito) || /^\d{0,2}\/\d{0,2}\/\d{1,4}$/.test(pulito)) {
    return pulito
  }
  const cifre = pulito.replace(/\D/g, '').slice(0, 8)
  return [cifre.slice(0, 2), cifre.slice(2, 4), cifre.slice(4)].filter(Boolean).join('/')
}

const testo = ref(testoDaIso(props.modelValue))
const inFocus = ref(false)

/** A riposo una data ammessa si legge come `14 set 2026`; con il focus torna `gg/mm/aaaa`, il formato in cui si scrive. */
const testoMostrato = computed(() => {
  const iso = isoAmmessa(testo.value)
  return !inFocus.value && iso ? formattaDataItalianaConMese(iso) : testo.value
})

/** Aggiorna il testo solo per cambi esterni (calendario, reset): mentre si scrive il valore è '' finché la data non è completa. */
watch(() => props.modelValue, (iso) => {
  if (iso !== isoAmmessa(testo.value)) {
    testo.value = testoDaIso(iso)
    nonValido.value = false
  }
})

const MARCATORE_INVISIBILE = '​'

/**
 * Se il testo filtrato coincide con quello attuale, Vue non aggiorna il DOM dell'input: il carattere
 * non valido appena digitato resterebbe visibile. Un marcatore invisibile temporaneo forza il resync,
 * stesso workaround di PlicaInput.vue.
 */
async function onTestoInput(valore: string | number) {
  const filtrato = formattaTesto(String(valore), testo.value)
  if (filtrato === testo.value) {
    testo.value = `${filtrato}${MARCATORE_INVISIBILE}`
    await nextTick()
  }
  applica(filtrato)
}

function applica(nuovo: string) {
  testo.value = nuovo
  const iso = isoAmmessa(nuovo)
  const eraNonValido = nonValido.value
  // In una costante: riletto subito, `nonValido` ha ancora il valore di prima finché la form non lo ripassa.
  const adessoNonValido = nuovo !== '' && iso === ''
  nonValido.value = adessoNonValido
  if (iso !== props.modelValue) emit('update:modelValue', iso)
  const completaMaNonValida = adessoNonValido && nuovo.length === 10
  // Il messaggio d'errore sta sotto il campo, dove il calendario lo coprirebbe.
  if (completaMaNonValida) aperto.value = false
  if (completaMaNonValida || (eraNonValido && nuovo === '')) emit('controlla')
}

let daPuntatore = false

/** Arrivando con Tab il testo si seleziona, come in ogni campo: si può scrivere subito un'altra data. */
async function onFocus(evento: FocusEvent) {
  inFocus.value = true
  const conPuntatore = daPuntatore
  daPuntatore = false
  if (conPuntatore) return
  // Il focus cambia il testo mostrato (da `14 set 2026` a `14/09/2026`): si seleziona quello nuovo.
  await nextTick()
  if (inFocus.value) (evento.target as HTMLInputElement).select()
}

function onBlur() {
  inFocus.value = false
  const completo = completaZeri(testo.value)
  if (completo !== testo.value) applica(completo)
  if (testo.value !== '' && isoAmmessa(testo.value) === '') emit('controlla')
}
</script>

<template>
  <Popover v-model:open="aperto">
    <template v-if="digitabile">
      <PopoverAnchor as-child>
        <div ref="ancora" class="relative w-full" @focusout="onUscita">
          <Input
            v-bind="$attrs"
            :id="id"
            type="text"
            inputmode="numeric"
            autocomplete="off"
            placeholder="gg/mm/aaaa"
            maxlength="10"
            :model-value="testoMostrato"
            :class="cn('pr-9', props.class)"
            @pointerdown="daPuntatore = !inFocus"
            @focus="onFocus"
            @blur="onBlur"
            @click="aperto = true"
            @update:model-value="onTestoInput"
          />
          <PopoverTrigger as-child>
            <button
              type="button"
              aria-label="Apri il calendario"
              title="Apri il calendario"
              class="absolute right-1 top-1/2 flex size-(--comando-xs) pointer-coarse:right-0 -translate-y-1/2 items-center justify-center rounded-md text-(--fg3) transition-colors hover:text-(--fg)"
            >
              <CalendarIcon :size="16" />
            </button>
          </PopoverTrigger>
        </div>
      </PopoverAnchor>
    </template>
    <PopoverTrigger v-else as-child>
      <Button
        v-bind="$attrs"
        :id="id"
        type="button"
        variant="outline"
        :class="cn(
          'w-full justify-start border-input bg-transparent px-2.5 py-1 text-left text-base font-normal hover:bg-transparent dark:bg-input/30 md:text-sm',
          !valore && 'text-muted-foreground',
          props.class,
        )"
      >
        <CalendarIcon :size="16" class="mr-2 shrink-0" />
        {{ testoVisualizzato }}
      </Button>
    </PopoverTrigger>
    <PopoverContent
      class="w-auto overflow-hidden p-0"
      @open-auto-focus="evitaFocusSulCalendario"
      @close-auto-focus="gestisciFocusAllaChiusura"
      @interact-outside="nonChiudereSulCampo"
    >
      <Calendar
        v-model="valore"
        :min-value="valoreMin"
        :max-value="valoreMax"
        locale="it"
        layout="month-and-year"
        :initial-focus="!digitabile"
      />
    </PopoverContent>
  </Popover>
</template>
