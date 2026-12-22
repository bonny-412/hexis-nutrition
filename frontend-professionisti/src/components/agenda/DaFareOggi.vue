<script setup lang="ts">
import { Checkbox } from '@/components/ui/checkbox'
import AppuntamentoMenu, { type AzioneAppuntamento } from '@/components/agenda/AppuntamentoMenu.vue'
import type { Appuntamento } from '@/api/agenda'
import { useMomento } from '@/composables/useAdesso'
import { etichettaEvento, titolo } from '@/utils/agendaStile'

/** Promemoria senza orario del giorno mostrato; `oggi` se quel giorno è oggi. */
defineProps<{ promemoria: Appuntamento[]; oggi?: boolean }>()
const emit = defineEmits<{
  azione: [appuntamento: Appuntamento, azione: AzioneAppuntamento]
  dettaglio: [appuntamento: Appuntamento]
}>()

const momento = useMomento()
</script>

<template>
  <aside class="bg-(--soft) p-3.5" data-test="agenda-da-fare">
    <h3 class="mb-2 font-heading text-base italic text-(--fg)">{{ oggi ? 'Da fare oggi' : 'Da fare' }}</h3>
    <ul class="flex flex-col gap-1">
      <li v-for="a in promemoria" :key="a.id" class="flex items-center gap-2.5">
        <Checkbox
          :model-value="a.fatto"
          :aria-label="`Fatto: ${titolo(a)}`"
          @update:model-value="emit('azione', a, a.fatto ? 'DA_FARE' : 'FATTO')"
        />
        <button
          type="button"
          class="min-w-0 flex-1 cursor-pointer truncate rounded-md py-1 text-left text-sm focus-visible:outline-2 focus-visible:outline-(--ring)"
          :class="a.fatto ? 'text-(--fg3) line-through' : 'text-(--fg)'"
          :title="etichettaEvento(a, momento)"
          :aria-label="etichettaEvento(a, momento)"
          :data-test="`agenda-evento-${a.id}`"
          @click="emit('dettaglio', a)"
        >
          {{ titolo(a) }}
        </button>
        <AppuntamentoMenu :appuntamento="a" @azione="(azione) => emit('azione', a, azione)" />
      </li>
    </ul>
  </aside>
</template>
