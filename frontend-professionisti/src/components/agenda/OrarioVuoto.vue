<script setup lang="ts">
import { computed, ref } from 'vue'
import { minutoDaPosizione, oraDaMinuti, ORA_ORIGINE_MIN, PX_PER_ORA } from '@/utils/agenda'

/**
 * Sfondo cliccabile di una colonna oraria, con l'anteprima dell'ora che verrebbe scelta.
 * Fuori dal Tab e dagli screen reader (sarebbero troppe fermate): da tastiera si usa «Nuovo».
 * Il contenitore deve essere `relative` e cominciare alle 07:00.
 */
/** Testo dell'anteprima: 12 px in Settimana, 14 in Giorno. */
defineProps<{ grande?: boolean }>()
const emit = defineEmits<{ scegli: [ora: string] }>()

const minuto = ref<number | null>(null)

function minutoSotto(evento: MouseEvent): number {
  return minutoDaPosizione(evento.clientY - (evento.currentTarget as HTMLElement).getBoundingClientRect().top)
}

const anteprima = computed(() =>
  minuto.value === null
    ? null
    : { ora: oraDaMinuti(minuto.value), top: ((minuto.value - ORA_ORIGINE_MIN) * PX_PER_ORA) / 60 },
)

function scegli(evento: MouseEvent) {
  // Sul tocco non arriva «mouseleave»: senza azzerarla l'anteprima resterebbe dopo la chiusura del dialog.
  minuto.value = null
  emit('scegli', oraDaMinuti(minutoSotto(evento)))
}
</script>

<template>
  <div
    class="absolute inset-0 cursor-pointer"
    aria-hidden="true"
    data-test="orario-vuoto"
    @mousemove="minuto = minutoSotto($event)"
    @mouseleave="minuto = null"
    @click="scegli($event)"
  >
    <!-- :style solo per top e altezza: dipendono dalla posizione del puntatore. -->
    <div
      v-if="anteprima"
      class="pointer-events-none absolute inset-x-0.5 rounded-md border border-dashed border-(--green) px-1.5 font-semibold leading-[30px] text-(--green-d)"
      :class="grande ? 'text-sm' : 'text-xs'"
      :style="{ top: `${anteprima.top}px`, height: `${PX_PER_ORA / 2}px` }"
    >
      {{ anteprima.ora }}
    </div>
  </div>
</template>
