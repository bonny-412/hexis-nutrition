<script setup lang="ts">
import { computed } from 'vue'
import type { Visita } from '@/api/pazienti'
import { ETICHETTE_PROTOCOLLO_PLICOMETRIA, formattaNumero, haCirconferenze } from '@/utils/visita'
import {
  indiciCirconferenze,
  indiciPlicometria,
  righeArti,
  righeComposizione,
  righePliche,
  righeTronco,
  testoNonRilevate,
} from '@/utils/misureVisita'

// Le misure di una visita dello Storico: colonne separate da linee, senza riquadri dentro il riquadro
// della visita (proposta P4, approvata il 26/12/2026). Le colonne senza dati non si mostrano.
const props = defineProps<{ visita: Visita; /** Nella pagina della visita quello che manca non si elenca. */ senzaMancanze?: boolean }>()

interface Colonna {
  titolo: string
  nota: string
  righe: Array<{ etichetta: string; valore: string; descrizione?: string }>
}

const conCirconferenze = computed(() => haCirconferenze(props.visita))
const arti = computed(() => righeArti(props.visita))

const colonne = computed<Colonna[]>(() => {
  const { plicometria } = props.visita
  const elenco: Colonna[] = []
  if (plicometria) {
    elenco.push(
      {
        titolo: 'Composizione',
        nota: 'Dalla plicometria',
        righe: [
          ...righeComposizione(props.visita),
          ...indiciPlicometria(props.visita).map((i) => ({ ...i, valore: formattaNumero(i.valore) })),
        ],
      },
      {
        titolo: 'Pliche',
        nota: ETICHETTE_PROTOCOLLO_PLICOMETRIA[plicometria.protocollo],
        righe: righePliche(props.visita).map((r) => ({ etichetta: r.etichetta, valore: `${formattaNumero(r.valore, 1)} mm` })),
      },
    )
  }
  if (conCirconferenze.value) {
    elenco.push({
      titolo: 'Tronco',
      nota: 'Circonferenze',
      righe: [
        ...righeTronco(props.visita).map((r) => ({ etichetta: r.etichetta, valore: `${formattaNumero(r.valore, 1)} cm` })),
        ...indiciCirconferenze(props.visita).map((i) => ({ etichetta: i.etichetta, valore: formattaNumero(i.valore) })),
      ],
    })
  }
  return elenco.filter((colonna) => colonna.righe.length)
})

const mancanze = computed(() => [
  props.visita.plicometria ? null : 'Nessuna plicometria registrata.',
  conCirconferenze.value ? null : 'Nessuna circonferenza registrata.',
  props.visita.bia ? null : 'Nessuna BIA registrata.',
].filter(Boolean).join(' '))

const CLASSE_COLONNA =
  'min-w-0 @min-[58rem]:max-w-88 @min-[58rem]:flex-1 @min-[58rem]:border-l @min-[58rem]:border-(--bd) @min-[58rem]:px-5.5 @min-[58rem]:first:border-l-0 @min-[58rem]:first:pl-0 @min-[58rem]:last:pr-0'
</script>

<template>
  <!-- `relative`: i testi `sr-only` sono `position: absolute` e senza un antenato posizionato allungano la pagina. -->
  <div class="relative @container">
    <div v-if="colonne.length || arti.length" class="mb-4 grid gap-x-6 gap-y-6 @min-[36rem]:grid-cols-2 @min-[58rem]:flex @min-[58rem]:gap-0">
      <section v-for="colonna in colonne" :key="colonna.titolo" :class="CLASSE_COLONNA" data-test="colonna-misure">
        <h4 class="font-heading text-base text-(--fg)">{{ colonna.titolo }}</h4>
        <p class="text-xs text-(--fg3)">{{ colonna.nota }}</p>
        <dl class="mt-1.5 divide-y divide-(--div) text-sm">
          <div v-for="riga in colonna.righe" :key="riga.etichetta" class="flex items-center justify-between gap-3 py-2">
            <dt class="text-(--fg2)" :title="riga.descrizione">
              {{ riga.etichetta }}<span v-if="riga.descrizione" class="sr-only">, {{ riga.descrizione }}</span>
            </dt>
            <dd class="shrink-0 font-semibold tabular-nums text-(--fg)">{{ riga.valore }}</dd>
          </div>
        </dl>
      </section>

      <section v-if="arti.length" :class="[CLASSE_COLONNA, '@min-[58rem]:flex-[1.3]']" data-test="colonna-misure">
        <h4 class="font-heading text-base text-(--fg)">Arti</h4>
        <p class="text-xs text-(--fg3)">Circonferenze in cm</p>
        <table class="mt-1.5 w-full text-sm">
          <caption class="sr-only">Circonferenze degli arti in centimetri, lato non dominante e dominante</caption>
          <thead>
            <tr class="text-xs text-(--fg3)">
              <td />
              <th scope="col" class="w-16 text-right font-normal whitespace-nowrap">Non dom.</th>
              <th scope="col" class="w-14 text-right font-normal">Dom.</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-(--div)">
            <tr v-for="riga in arti" :key="riga.etichetta">
              <th scope="row" class="py-2 text-left font-normal text-(--fg2)">{{ riga.etichetta }}</th>
              <td v-for="(valore, i) in [riga.valoreNonDominante, riga.valoreDominante]" :key="i" class="py-2 text-right font-semibold tabular-nums text-(--fg)">
                <template v-if="valore !== null">{{ formattaNumero(valore, 1) }}</template>
                <span v-else class="font-normal text-(--fg3)">—</span>
              </td>
            </tr>
          </tbody>
        </table>
      </section>
    </div>

    <p v-if="conCirconferenze && testoNonRilevate(visita)" class="mb-1 text-xs text-(--fg3)">{{ testoNonRilevate(visita) }}</p>
    <p v-if="mancanze && !senzaMancanze" class="text-xs text-(--fg3)">{{ mancanze }}</p>
  </div>
</template>
