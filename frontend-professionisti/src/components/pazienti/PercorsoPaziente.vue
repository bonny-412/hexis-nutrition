<script setup lang="ts">
import { computed, nextTick, onMounted, ref, useTemplateRef } from 'vue'
import { ArrowDown, ArrowUp, ChartLine, ChevronRight } from '@lucide/vue'
import type { Paziente, Visita } from '@/api/pazienti'
import { cerca as cercaPiani, type PianoAlimentareRigaLista } from '@/api/pianiAlimentari'
import { Button } from '@/components/ui/button'
import { useMomento } from '@/composables/useAdesso'
import type { Andamento, AndamentoPaziente } from '@/utils/andamento'
import { conArticolo, formattaDataBreve, formattaDataItalianaConMese } from '@/utils/data'
import { esitoVariazione, type EsitoVariazione, type ParametroClinico } from '@/utils/obiettivo'
import { formattaNumero } from '@/utils/visita'
import PercorsoCurva from './PercorsoCurva.vue'

// Indicatori e curva dentro la fascia del paziente: un clic su un indicatore cambia la misura disegnata.
const props = defineProps<{
  paziente: Paziente
  visite: Visita[]
  andamento: AndamentoPaziente
  caricamento: boolean
  /** Solo in Panoramica: nelle altre schede restano gli indicatori, così il contenuto resta in alto. */
  conCurva: boolean
  /** Sul telefono: riquadro bianco in Panoramica, un indicatore alla volta con gli altri in elenco. */
  unoAllaVolta?: boolean
}>()

type Misura = keyof AndamentoPaziente

interface DefinizioneMisura {
  id: Misura
  etichetta: string
  nome: string
  inUnita: string
  /** Dopo il valore: «69,70 kg», «23,00%». */
  suffisso: string
  /** Dopo la variazione: i punti percentuali non sono una percentuale. */
  suffissoDelta: string
  decimali: number
  parametro: ParametroClinico
  /** Peso e BMI ci sono sempre, con un trattino se manca il valore; le altre solo se misurate. */
  sempre: boolean
}

const MISURE: DefinizioneMisura[] = [
  { id: 'peso', etichetta: 'Peso attuale', nome: 'Peso', inUnita: 'in kg', suffisso: ' kg', suffissoDelta: ' kg', decimali: 2, parametro: 'peso', sempre: true },
  { id: 'bmi', etichetta: 'BMI', nome: 'BMI', inUnita: '', suffisso: '', suffissoDelta: '', decimali: 1, parametro: 'bmi', sempre: true },
  { id: 'percentualeGrassoCorporeo', etichetta: '% Massa grassa', nome: 'Massa grassa', inUnita: 'in %', suffisso: '%', suffissoDelta: ' pt', decimali: 2, parametro: 'percentualeGrasso', sempre: false },
  { id: 'massaMagra', etichetta: 'Massa magra', nome: 'Massa magra', inUnita: 'in kg', suffisso: ' kg', suffissoDelta: ' kg', decimali: 2, parametro: 'massaMagra', sempre: false },
]

/** Verde e rosso sul petrolio non si leggono: il giudizio sta in una targhetta chiara. */
const CLASSE_TARGHETTA: Record<EsitoVariazione, string> = {
  positivo: 'rounded-full bg-(--mint) px-1.5 text-(--green-d)',
  negativo: 'rounded-full bg-(--surf) px-1.5 text-(--danger)',
  neutro: 'text-(--on-hero-2)',
}

const CLASSE_GIUDIZIO: Record<EsitoVariazione, string> = {
  positivo: 'text-(--green-d)',
  negativo: 'text-(--danger)',
  neutro: 'text-(--fg2)',
}

const momento = useMomento()
const ultimaVisita = computed(() => props.visite.at(-1) ?? null)

// Data dell'indicatore quando il suo ultimo valore non viene dall'ultima visita; altrimenti null.
// Si guarda la plicometria e non la data: due visite possono cadere nello stesso giorno.
function dataSeNonDallUltimaVisita({ punti }: Andamento): string | null {
  const data = punti.at(-1)?.data
  return data && !ultimaVisita.value?.plicometria ? formattaDataItalianaConMese(data) : null
}

/** «1,80 kg in più», «0,60 punti in meno», «Invariato». */
function frase(delta: number, m: DefinizioneMisura): string {
  const testo = formattaNumero(Math.abs(delta), m.decimali)
  if (testo === formattaNumero(0, m.decimali)) return 'Invariato'
  return `${testo}${m.suffissoDelta === ' pt' ? ' punti' : m.suffissoDelta} in ${delta > 0 ? 'più' : 'meno'}`
}

/** «del 9 nov», ma «dell'8 nov» e «dell'11 nov». */
function delGiorno(iso: string): string {
  const data = formattaDataBreve(iso)
  return conArticolo('del', data)
}

const indicatori = computed(() =>
  MISURE.filter((m) => m.sempre || props.caricamento || props.andamento[m.id].ultimo !== null).map((m) => {
    const { ultimo, delta, punti } = props.andamento[m.id]
    return {
      ...m,
      valore: ultimo === null ? '—' : `${formattaNumero(ultimo, m.decimali)}${m.suffisso}`,
      delta: delta === null ? null : { verso: Math.sign(delta), testo: `${formattaNumero(Math.abs(delta), m.decimali)}${m.suffissoDelta} vs prec.` },
      classeDelta: CLASSE_TARGHETTA[esitoVariazione(ultimaVisita.value?.obiettivo, m.parametro, delta)],
      classeGiudizio: CLASSE_GIUDIZIO[esitoVariazione(ultimaVisita.value?.obiettivo, m.parametro, delta)],
      variazione: delta === null ? null : frase(delta, m),
      deltaBreve: delta === null ? '' : formattaNumero(Math.abs(delta), m.decimali),
      precedente: punti.at(-2)?.data ?? null,
      data: m.sempre ? null : dataSeNonDallUltimaVisita(props.andamento[m.id]),
      // Un solo valore, o più valori dello stesso giorno, non sono una curva.
      disegnabile: props.conCurva && !props.caricamento && punti[0]?.data !== punti.at(-1)?.data,
      misurazioni: punti.length,
    }
  }),
)

/** Sul telefono la tiene la pagina: cambiando sezione il riquadro si smonta e la scelta andrebbe persa. */
const scelta = defineModel<Misura>('scelta', { default: 'peso' })
const attiva = computed(() => indicatori.value.find((m) => m.id === scelta.value && m.disegnabile) ?? indicatori.value.find((m) => m.disegnabile) ?? null)

/** Sul telefono si sceglie anche una misura senza curva: se ne legge il valore. */
const inPrimoPiano = computed(() => indicatori.value.find((m) => m.id === scelta.value) ?? indicatori.value[0]!)
const altreMisure = computed(() => indicatori.value.filter((m) => m.id !== inPrimoPiano.value.id))
const titoloMisura = useTemplateRef<HTMLElement>('titoloMisura')
async function mostra(id: Misura) {
  scelta.value = id
  // La riga toccata sparisce dall'elenco: il fuoco va sulla misura appena aperta, che così viene anche letta.
  await nextTick()
  titoloMisura.value?.focus()
}

const piani = ref<PianoAlimentareRigaLista[]>([])
onMounted(async () => {
  try {
    // I più recenti: la curva copre le ultime visite, uno storico più lungo resterebbe fuori dall'asse.
    piani.value = (await cercaPiani({ pazienteId: props.paziente.id, escludiBozze: true, ordinaPer: 'dataInizio', direzione: 'desc', dimensione: 20 })).contenuto
  } catch {
    // La curva resta utile anche senza i piani, che hanno la loro scheda.
  }
})
</script>

<template>
  <section v-if="unoAllaVolta" class="overflow-clip rounded-2xl border border-(--bd) bg-(--surf)" aria-label="Andamento" data-test="percorso-paziente">
    <div class="px-5 pt-4">
      <h2 ref="titoloMisura" tabindex="-1" class="text-sm font-semibold text-(--fg2) outline-none">{{ inPrimoPiano.nome }}</h2>
      <div v-if="caricamento" class="mt-1 mb-4 h-10 w-36 rounded bg-(--hover) motion-safe:animate-pulse" role="status"><span class="sr-only">Caricamento dell'andamento</span></div>
      <template v-else>
        <p class="font-heading text-[34px] leading-tight text-(--fg) tabular-nums">{{ inPrimoPiano.valore }}</p>
        <p v-if="inPrimoPiano.data" class="text-xs text-(--fg3)">Visita {{ conArticolo('del', inPrimoPiano.data) }}</p>
        <p class="text-sm text-(--fg2)" data-test="variazione">
          <template v-if="inPrimoPiano.variazione">
            <span class="font-semibold" :class="inPrimoPiano.classeGiudizio">{{ inPrimoPiano.variazione }}</span> rispetto alla visita {{ delGiorno(inPrimoPiano.precedente!) }}
          </template>
          <template v-else-if="inPrimoPiano.misurazioni === 1">Una sola misurazione</template>
        </p>
      </template>
    </div>
    <!-- La curva è disegnata per la fascia verde: qui gli stessi colori diventano quelli di un riquadro bianco. -->
    <PercorsoCurva
      v-if="inPrimoPiano.disegnabile"
      class="mt-3 px-1 pb-4 [--hero-d:var(--mint)] [--hero:var(--surf)] [--lime:var(--fg)] [--on-hero-2:var(--fg3)] [--on-hero:var(--green-d)] [--on-lime:var(--surf)] [&>p]:px-4"
      :nome="inPrimoPiano.nome"
      :in-unita="inPrimoPiano.inUnita"
      :andamento="andamento[inPrimoPiano.id]"
      :decimali="inPrimoPiano.decimali"
      :piani="piani"
      :paziente-id="paziente.id"
      :prossima-visita="paziente.archiviato ? null : (paziente.prossimaVisita?.slice(0, 10) ?? null)"
      :oggi="momento.oggi"
    />
    <div v-else class="h-4" />
    <ul v-if="!caricamento" aria-label="Altri indicatori">
      <li v-for="m in altreMisure" :key="m.id" class="border-t border-(--div)">
        <Button
          type="button"
          variant="ghost"
          class="grid h-12 w-full grid-cols-[minmax(0,1fr)_auto_3.5rem_1rem] items-center gap-1.5 rounded-none px-5 max-[359px]:pr-3 text-left text-sm font-medium text-(--fg) focus-visible:ring-inset"
          :data-test="`indicatore-${m.id}`"
          @click="mostra(m.id)"
        >
          <span class="truncate">{{ m.nome }}</span>
          <span class="font-heading text-[17px] tabular-nums">{{ m.valore }}</span>
          <span class="inline-flex items-center justify-end gap-0.5 text-[13px] font-semibold tabular-nums" :class="m.classeGiudizio">
            <template v-if="m.delta">
              <ArrowDown v-if="m.delta.verso < 0" class="size-3" aria-label="In calo" />
              <ArrowUp v-else-if="m.delta.verso > 0" class="size-3" aria-label="In aumento" />
              {{ m.deltaBreve }}
            </template>
          </span>
          <ChevronRight class="size-4 text-(--fg3)" aria-hidden="true" />
        </Button>
      </li>
    </ul>
  </section>

  <div v-else class="@container" data-test="percorso-paziente">
    <div class="grid grid-cols-2 gap-2 @min-[36rem]:grid-cols-4">
      <component
        :is="m.disegnabile ? Button : 'div'"
        v-for="m in indicatori"
        :key="m.id"
        v-bind="m.disegnabile ? { type: 'button', variant: 'ghost', 'aria-pressed': attiva?.id === m.id, title: `Mostra la curva: ${m.nome}` } : {}"
        class="relative flex h-auto flex-col items-start justify-start gap-0 rounded-xl border px-3 py-2 text-left text-(--on-hero)"
        :class="!m.disegnabile ? 'cursor-default border-(--on-hero)/20' : 'cursor-pointer border-(--on-hero)/50 hover:border-(--on-hero) hover:bg-white/15 hover:text-(--on-hero) focus-visible:ring-(--lime) dark:hover:bg-white/10 aria-pressed:border-(--on-hero) aria-pressed:bg-(--hero-d)'"
        :data-test="`indicatore-${m.id}`"
        @click="m.disegnabile && (scelta = m.id)"
      >
        <span class="text-xs font-semibold">{{ m.etichetta }}</span>
        <!-- Dice che un clic mostra la curva: senza, gli indicatori sembravano solo numeri. -->
        <ChartLine v-if="m.disegnabile" :size="14" class="absolute top-2.5 right-2.5 size-3.5" :class="attiva?.id === m.id ? 'text-(--lime)' : 'text-(--on-hero-2)'" aria-hidden="true" />
        <span v-if="caricamento" class="mt-2 h-6 w-16 rounded bg-white/20 motion-safe:animate-pulse" />
        <template v-else>
          <span class="font-heading text-2xl leading-tight @min-[48rem]:text-3xl">{{ m.valore }}</span>
          <span v-if="m.data" class="text-xs font-normal text-(--on-hero-2)" :data-test="m.id === 'massaMagra' ? 'data-massa-magra' : 'data-massa-grassa'">Visita {{ conArticolo('del', m.data) }}</span>
          <span v-if="m.delta" class="mt-0.5 inline-flex items-center gap-0.5 text-xs leading-5 font-medium" :class="m.classeDelta">
            <ArrowDown v-if="m.delta.verso < 0" :size="12" class="size-3" aria-label="In calo" />
            <ArrowUp v-else-if="m.delta.verso > 0" :size="12" class="size-3" aria-label="In aumento" />
            {{ m.delta.testo }}
          </span>
          <span v-else-if="conCurva && m.misurazioni === 1 && visite.length > 1" class="mt-0.5 text-xs leading-5 font-normal text-(--on-hero-2)">Una sola misurazione</span>
        </template>
      </component>
    </div>

    <PercorsoCurva
      v-if="attiva"
      class="mt-3"
      :nome="attiva.nome"
      :in-unita="attiva.inUnita"
      :andamento="andamento[attiva.id]"
      :decimali="attiva.decimali"
      :piani="piani"
      :paziente-id="paziente.id"
      :prossima-visita="paziente.archiviato ? null : (paziente.prossimaVisita?.slice(0, 10) ?? null)"
      :oggi="momento.oggi"
    />
  </div>
</template>
