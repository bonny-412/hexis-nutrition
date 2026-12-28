<script setup lang="ts">
// Un gruppo delle Impostazioni: il titolo fa da indice a sinistra, le voci stanno in una sola card a destra. Sotto i 1024 px il titolo va sopra.
defineProps<{ titolo: string; descrizione: string }>()
</script>

<template>
  <section class="grid gap-3 lg:grid-cols-[13.75rem_minmax(0,1fr)] lg:gap-8">
    <div class="lg:pt-5">
      <h2 class="font-heading text-lg font-semibold text-(--fg)">{{ titolo }}</h2>
      <p class="mt-0.5 text-sm text-(--fg3)">{{ descrizione }}</p>
    </div>
    <div class="min-w-0 rounded-2xl border border-(--bd) bg-(--surf)"><slot /></div>
  </section>
</template>
