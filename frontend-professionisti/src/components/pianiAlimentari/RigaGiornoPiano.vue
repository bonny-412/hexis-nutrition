<script setup lang="ts">
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { Button } from '@/components/ui/button'

/** Totali del giorno aperto, con le frecce per cambiarlo. Chi la usa la tiene in vista mentre si scorrono i pasti. */
defineProps<{
  etichetta: string
  misure: { label: string; val: number; unit: string; target: number; pct: number; colore: string; principale: boolean }[]
}>()
const emit = defineEmits<{ sposta: [passo: 1 | -1] }>()
</script>

<template>
  <div class="@container rounded-xl border border-(--bd) bg-(--surf)">
    <div class="grid grid-cols-6 items-center gap-x-3.5 gap-y-1.5 px-3 pt-1.5 pb-2.5 @min-[52rem]:grid-cols-[auto_1.35fr_1fr_1fr_1fr] @min-[52rem]:px-4 @min-[52rem]:py-2.5 @min-[62rem]:gap-x-5">
      <div class="col-span-3 -ml-2 flex items-center @min-[52rem]:col-span-1 @min-[52rem]:gap-1">
        <Button type="button" variant="ghost" size="icon" aria-label="Giorno precedente" title="Giorno precedente" data-test="giorno-precedente" @click="emit('sposta', -1)">
          <ChevronLeft :size="16" />
        </Button>
        <h2 class="w-20 text-center font-heading text-[15px] text-(--fg) @min-[52rem]:w-26 @min-[52rem]:text-[17px]" aria-live="polite">{{ etichetta }}</h2>
        <Button type="button" variant="ghost" size="icon" aria-label="Giorno successivo" title="Giorno successivo" data-test="giorno-successivo" @click="emit('sposta', 1)">
          <ChevronRight :size="16" />
        </Button>
      </div>

      <div class="contents" data-test="macro-card-giorno">
        <div v-for="m in misure" :key="m.label" class="min-w-0 @min-[52rem]:col-span-1" :class="m.principale ? 'col-span-3' : 'col-span-2'">
          <div
            class="flex justify-between gap-x-2 whitespace-nowrap @min-[52rem]:flex-row @min-[52rem]:items-baseline"
            :class="m.principale ? 'items-baseline' : 'flex-col'"
          >
            <!-- Da stretto l'energia si riconosce da «kcal»: l'etichetta resta per i lettori di schermo. -->
            <span class="text-xs font-medium text-(--fg3)" :class="m.principale && '@max-[52rem]:sr-only'">{{ m.label }}</span>
            <span class="font-heading text-[15px] tabular-nums text-(--fg) @min-[52rem]:text-[17px]" :class="m.principale && 'ml-auto'">
              {{ m.val }}<span class="font-sans text-xs font-normal text-(--fg3)" :class="m.principale ? 'ml-1.5' : 'ml-0.5'">{{ m.principale && m.target > 0 ? `di ${Math.round(m.target)} ` : '' }}{{ m.unit }}</span>
            </span>
          </div>
          <div class="mt-1 h-1 overflow-hidden rounded-full bg-(--div)">
            <div class="h-full rounded-full transition-[width] duration-200 motion-reduce:transition-none" :style="{ width: `${m.pct}%`, background: m.colore }" />
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
