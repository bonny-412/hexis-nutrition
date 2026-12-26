<script setup lang="ts">
import { computed } from 'vue'
import type { Visita } from '@/api/pazienti'
import { ETICHETTE_PROTOCOLLO_PLICOMETRIA, formattaNumero } from '@/utils/visita'
import { indiciPlicometria, righeComposizione, righePliche } from '@/utils/misureVisita'

// Stessa struttura di `CirconferenzeCard`: indici in testa, poi i risultati, poi le misure rilevate.
// Usata nella Panoramica (ultima visita) e nel riepilogo accanto al form di visita.
const props = withDefaults(
  defineProps<{
    visita: Visita | null
    /** Testo accanto al titolo, es. "Ultima visita, 25 nov 2026". */
    didascalia?: string
    testoVuoto?: string
    /** Dentro un'altra card: fondo tenue invece di bordo, come gli altri blocchi annidati. */
    annidata?: boolean
  }>(),
  { didascalia: undefined, testoVuoto: "Nessuna plicometria registrata per l'ultima visita.", annidata: false },
)

const ultima = computed<Visita | null>(() => props.visita)
const plicometria = computed(() => ultima.value?.plicometria ?? null)

const composizione = computed(() => righeComposizione(ultima.value))
const indici = computed(() => indiciPlicometria(ultima.value))
const pliche = computed(() => righePliche(ultima.value))
</script>

<template>
  <!-- `relative`: i testi `sr-only` sono `position: absolute`; senza un antenato posizionato allungano la pagina (doppio scroll). -->
  <div
    class="relative"
    :class="annidata ? 'rounded-xl bg-(--soft) p-4' : plicometria ? 'rounded-2xl border border-(--bd) bg-(--surf) p-5' : 'rounded-2xl border border-dashed border-(--bd2) px-5 py-3.5'"
    data-test="card-plicometria">
    <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
      <h3 class="font-heading text-base text-(--fg)">Plicometria</h3>
      <p v-if="didascalia && plicometria" class="text-xs text-(--fg3)">{{ didascalia }}</p>
    </div>

    <template v-if="plicometria">
      <div class="mt-3 grid grid-cols-2 gap-2">
        <div
          v-for="indice in indici"
          :key="indice.etichetta"
          class="rounded-xl bg-(--mint) px-3 py-2.5"
          data-test="indice-plicometria"
        >
          <p class="text-xs text-(--fg2)" :title="indice.descrizione">
            {{ indice.etichetta }}<span class="sr-only">, {{ indice.descrizione }}</span>
          </p>
          <p class="mt-0.5 text-lg font-semibold tabular-nums text-(--green-d)">{{ formattaNumero(indice.valore) }}</p>
        </div>
      </div>

      <section class="mt-4">
        <h4 class="mb-1 text-xs text-(--fg3)">Composizione</h4>
        <dl class="divide-y divide-(--div) text-sm">
          <div v-for="riga in composizione" :key="riga.etichetta" class="flex items-center justify-between gap-3 py-2">
            <dt class="text-(--fg3)">{{ riga.etichetta }}</dt>
            <dd class="font-semibold tabular-nums text-(--fg)">{{ riga.valore }}</dd>
          </div>
        </dl>
      </section>

      <section v-if="pliche.length" class="mt-4">
        <h4 class="mb-1 text-xs text-(--fg3)">Pliche</h4>
        <dl class="divide-y divide-(--div) text-sm">
          <div v-for="riga in pliche" :key="riga.chiave" class="flex items-center justify-between gap-3 py-2">
            <dt class="text-(--fg3)">{{ riga.etichetta }}</dt>
            <dd class="font-semibold tabular-nums text-(--fg)">{{ formattaNumero(riga.valore, 1) }} mm</dd>
          </div>
        </dl>
      </section>

      <p class="mt-3 border-t border-dashed border-(--bd2) pt-2.5 text-xs text-(--fg3)" data-test="plicometria-protocollo">
        Protocollo {{ ETICHETTE_PROTOCOLLO_PLICOMETRIA[plicometria.protocollo] }}
      </p>
    </template>

    <p v-else class="mt-3 text-sm text-(--fg3)">{{ testoVuoto }}</p>
  </div>
</template>
