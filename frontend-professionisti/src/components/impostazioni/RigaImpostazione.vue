<script setup lang="ts">
import { ref } from 'vue'

// Una voce dentro la card di un GruppoImpostazioni: titolo e spiegazione, poi il comando. Tra una voce e l'altra c'è una linea.
defineProps<{
  titolo: string
  /** Il comando sta a destra del testo, da 640 px. */
  affiancata?: boolean
}>()
defineSlots<{ default?: () => unknown; descrizione?: () => unknown; sotto?: () => unknown; finestre?: () => unknown }>()

const titoloEl = ref<HTMLElement | null>(null)
defineExpose({ titoloEl })
</script>

<template>
  <section
    class="grid gap-4 border-t border-(--div) p-5 text-sm first:border-t-0"
    :class="{ 'sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center sm:gap-x-8': affiancata }"
  >
    <div class="min-w-0 max-w-xl">
      <h3 ref="titoloEl" class="font-heading text-base font-semibold text-(--fg)">{{ titolo }}</h3>
      <div class="mt-0.5 text-(--fg3)"><slot name="descrizione" /></div>
    </div>
    <div class="min-w-0"><slot /></div>
    <!-- Sotto testo e comando, a tutta larghezza. -->
    <div v-if="$slots.sotto" class="min-w-0" :class="{ 'sm:col-span-2': affiancata }"><slot name="sotto" /></div>
    <slot name="finestre" />
  </section>
</template>
