<script setup lang="ts">
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { Button } from '@/components/ui/button'

/** Sul telefono, quando il pannello della settimana è uscito dallo schermo: giorno, kcal e frecce in una riga. */
defineProps<{ etichetta: string; kcal: number; obiettivo: number }>()
const emit = defineEmits<{ sposta: [passo: 1 | -1] }>()
</script>

<template>
  <div data-test="riga-sottile" class="flex items-center justify-between rounded-xl border border-(--bd) bg-(--surf) py-1 pr-3 pl-1 shadow-(--elev)">
    <div class="flex items-center">
      <Button type="button" variant="ghost" size="icon" aria-label="Giorno precedente" @click="emit('sposta', -1)"><ChevronLeft :size="18" /></Button>
      <span class="w-22 text-center font-heading text-[15px] text-(--fg)">{{ etichetta }}</span>
      <Button type="button" variant="ghost" size="icon" aria-label="Giorno successivo" @click="emit('sposta', 1)"><ChevronRight :size="18" /></Button>
    </div>
    <p class="whitespace-nowrap text-xs text-(--fg3)">
      <span class="mr-0.5 font-heading text-base tabular-nums text-(--fg)">{{ Math.round(kcal) }}</span>
      {{ obiettivo > 0 ? `di ${Math.round(obiettivo)} kcal` : 'kcal' }}
    </p>
  </div>
</template>
