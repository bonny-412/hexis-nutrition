<script setup lang="ts">
// Come arrivano gli appuntamenti su Google, con o senza i dettagli. I titoli sono quelli di ConversioneEventi.java: se cambiano lì, cambiano qui.
defineProps<{ dettagli: boolean }>()

const ESEMPI = [
  { ora: '09:00', completo: 'Visita – Luca Bianchi', ridotto: 'Visita', colori: 'bg-(--ev-studio) text-(--ev-studio-fg)' },
  { ora: '11:30', completo: 'Videoconsulto – Sara Conti', ridotto: 'Videoconsulto', colori: 'bg-(--ev-video) text-(--ev-video-fg)' },
  { ora: '15:00', completo: 'Chiamare il commercialista', ridotto: 'Promemoria', colori: 'bg-(--ev-promemoria) text-(--ev-promemoria-fg)' },
] as const
</script>

<template>
  <figure class="rounded-xl bg-(--bg) p-3.5" data-test="anteprima-google">
    <figcaption class="mb-2 text-xs font-medium text-(--fg3)">Esempio di come si vede su Google</figcaption>
    <ul class="space-y-1.5">
      <li v-for="e in ESEMPI" :key="e.ora" class="flex gap-2.5 rounded-lg px-2.5 py-2 text-[13px] font-medium" :class="e.colori">
        <span class="tabular-nums">{{ e.ora }}</span>
        <span class="min-w-0">{{ dettagli ? e.completo : e.ridotto }}</span>
      </li>
    </ul>
  </figure>
</template>
