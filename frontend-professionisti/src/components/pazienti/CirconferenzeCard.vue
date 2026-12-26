<script setup lang="ts">
import { computed } from 'vue'
import type { Visita } from '@/api/pazienti'
import { formattaNumero, haCirconferenze } from '@/utils/visita'
import { indiciCirconferenze, righeArti, righeTronco, testoNonRilevate } from '@/utils/misureVisita'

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
  { didascalia: undefined, testoVuoto: "Nessuna circonferenza registrata per l'ultima visita.", annidata: false },
)

const ultima = computed<Visita | null>(() => props.visita)

const conMisure = computed(() => haCirconferenze(ultima.value))
const tronco = computed(() => righeTronco(ultima.value))
const arti = computed(() => righeArti(ultima.value))
const indici = computed(() => indiciCirconferenze(ultima.value))
const nonRilevate = computed(() => testoNonRilevate(ultima.value))
</script>

<template>
  <div
    :class="annidata ? 'rounded-xl bg-(--soft) p-4' : conMisure ? 'rounded-2xl border border-(--bd) bg-(--surf) p-5' : 'rounded-2xl border border-dashed border-(--bd2) px-5 py-3.5'"
    data-test="card-circonferenze">
    <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
      <h3 class="font-heading text-base text-(--fg)">Circonferenze</h3>
      <p v-if="didascalia && conMisure" class="text-xs text-(--fg3)">{{ didascalia }}</p>
    </div>

    <template v-if="conMisure">
      <!-- Indici derivati in testa: riassumono vita, fianchi e altezza in un numero. -->
      <div v-if="indici.length" class="mt-3 grid grid-cols-2 gap-2">
        <div
          v-for="indice in indici"
          :key="indice.etichetta"
          class="rounded-xl bg-(--mint) px-3 py-2.5"
          data-test="indice-circonferenze"
        >
          <p class="text-xs text-(--fg2)">{{ indice.etichetta }}</p>
          <p class="mt-0.5 text-lg font-semibold tabular-nums text-(--green-d)">{{ formattaNumero(indice.valore) }}</p>
        </div>
      </div>

      <section v-if="tronco.length" class="mt-4">
        <h4 class="mb-1 text-xs text-(--fg3)">Tronco</h4>
        <dl class="divide-y divide-(--div) text-sm">
          <div v-for="riga in tronco" :key="riga.chiave" class="flex items-center justify-between gap-3 py-2">
            <dt class="text-(--fg3)">{{ riga.etichetta }}</dt>
            <dd class="font-semibold tabular-nums text-(--fg)">{{ formattaNumero(riga.valore, 1) }} cm</dd>
          </div>
        </dl>
      </section>

      <section v-if="arti.length" class="mt-4">
        <table class="w-full table-fixed text-sm">
          <caption class="sr-only">Circonferenze degli arti in centimetri, lato non dominante e dominante</caption>
          <thead>
            <tr class="text-xs text-(--fg3)">
              <th scope="col" class="pb-1 text-left font-normal">Arti</th>
              <th scope="col" class="w-20 pb-1 text-right font-normal">Non dom.</th>
              <th scope="col" class="w-20 pb-1 text-right font-normal">Dom.</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-(--div)">
            <tr v-for="riga in arti" :key="riga.etichetta">
              <th scope="row" class="py-2 text-left font-normal text-(--fg3)">{{ riga.etichetta }}</th>
              <td class="py-2 text-right font-semibold tabular-nums text-(--fg)">
                <template v-if="riga.valoreNonDominante !== null">{{ formattaNumero(riga.valoreNonDominante, 1) }}</template>
                <span v-else class="font-normal text-(--fg3)">—</span>
              </td>
              <td class="py-2 text-right font-semibold tabular-nums text-(--fg)">
                <template v-if="riga.valoreDominante !== null">{{ formattaNumero(riga.valoreDominante, 1) }}</template>
                <span v-else class="font-normal text-(--fg3)">—</span>
              </td>
            </tr>
          </tbody>
        </table>
        <p class="mt-1 text-right text-[11px] text-(--fg3)">valori in cm</p>
      </section>

      <p
        v-if="nonRilevate"
        class="mt-3 border-t border-dashed border-(--bd2) pt-2.5 text-xs text-(--fg3)"
        data-test="circonferenze-non-rilevate"
      >
        {{ nonRilevate }}
      </p>
    </template>

    <p v-else class="mt-3 text-sm text-(--fg3)">{{ testoVuoto }}</p>
  </div>
</template>
