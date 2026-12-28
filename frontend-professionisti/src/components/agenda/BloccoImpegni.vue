<script setup lang="ts">
import { computed } from 'vue'
import { CircleAlert } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { useMomento } from '@/composables/useAdesso'
import { oraDaMinuti } from '@/utils/agenda'
import { aspettoEvento, contaImpegni, daConcludere, etichettaEvento, titolo } from '@/utils/agendaStile'

// Più impegni sovrapposti in un solo riquadro, quando sfalsati si coprirebbero i nomi. Il clic apre il popup che li scorre.
const props = defineProps<{ eventi: Appuntamento[]; inizioMin: number; fineMin: number; altezzaPx: number; giorno: string }>()

/** Altezza di una riga, uguale a `leading-[15px]` nel template. */
const RIGA_PX = 15

const COLORI: Record<Appuntamento['tipo'], string> = {
  VISITA_STUDIO: 'text-(--ev-studio-fg)',
  VIDEOCONSULTO: 'text-(--ev-video-fg)',
  PROMEMORIA: 'text-(--ev-promemoria-fg)',
  BLOCCO: 'text-(--ev-chiusura-fg)',
}

const momento = useMomento()
const conteggio = computed(() => contaImpegni(props.eventi))
const orario = computed(() => `${oraDaMinuti(props.inizioMin)}–${oraDaMinuti(props.fineMin)}`)
const righe = computed(() =>
  props.eventi.map((a) => ({
    a,
    nome: titolo(a),
    sospeso: daConcludere(a, momento.value),
    classi: aspettoEvento(a, momento.value) === 'annullato' ? 'text-(--fg3) line-through' : COLORI[a.tipo],
  })),
)
const sospeso = computed(() => righe.value.some((r) => r.sospeso))

/** Cosa entra nell'altezza: numero e nomi; solo i nomi; numero, primi nomi e «altre N»; numero e orario. */
const contenuto = computed(() => {
  const posti = Math.max(1, Math.floor((props.altezzaPx - 2) / RIGA_PX))
  const n = righe.value.length
  if (n < posti) return { numero: conteggio.value, nomi: righe.value, coda: null }
  if (n === posti) return { numero: null, nomi: righe.value, coda: null }
  if (posti === 1) return { numero: `${conteggio.value} alle ${oraDaMinuti(props.inizioMin)}`, nomi: [], coda: null }
  if (posti === 2) return { numero: conteggio.value, nomi: [], coda: orario.value }
  return { numero: conteggio.value, nomi: righe.value.slice(0, posti - 2), coda: `${conteggio.value.endsWith('impegni') ? 'altri' : 'altre'} ${n - posti + 2}` }
})

const etichetta = computed(() => `${conteggio.value}, ${orario.value}: ${props.eventi.map((a) => etichettaEvento(a, momento.value)).join('; ')}`)
</script>

<template>
  <button
    type="button"
    class="absolute flex cursor-pointer scroll-ml-14 scroll-mt-32 flex-col overflow-hidden rounded-[6px] border bg-(--ev-gruppo) px-1.5 text-left text-xs leading-[15px] transition-[filter] hover:brightness-97 focus-visible:z-20! focus-visible:outline-2 focus-visible:outline-(--ring) dark:hover:brightness-115"
    :class="sospeso
      ? 'border-(--warn-fg) shadow-[3px_3px_0_-1px_var(--ev-gruppo),3px_3px_0_0_var(--warn-fg)]'
      : 'border-(--ev-gruppo-bd) shadow-[3px_3px_0_-1px_var(--ev-gruppo),3px_3px_0_0_var(--ev-gruppo-bd)]'"
    :title="etichetta"
    :aria-label="`${giorno}, ${etichetta}`"
    aria-haspopup="dialog"
  >
    <span v-if="contenuto.numero" class="flex w-full items-center gap-1 font-bold text-(--green-d)">
      <CircleAlert v-if="sospeso" :size="12" class="flex-none text-(--warn-fg)" aria-hidden="true" />
      <span class="truncate">{{ contenuto.numero }}</span>
    </span>
    <span v-for="r in contenuto.nomi" :key="r.a.id" class="flex w-full items-center gap-1" :class="r.classi">
      <span class="flex-none font-semibold tabular-nums">{{ r.a.oraInizio }}</span>
      <CircleAlert v-if="!contenuto.numero && r.sospeso" :size="11" class="flex-none text-(--warn-fg)" aria-hidden="true" />
      <span class="truncate">{{ r.nome }}</span>
    </span>
    <span v-if="contenuto.coda" class="w-full truncate text-(--fg2)">{{ contenuto.coda }}</span>
  </button>
</template>
