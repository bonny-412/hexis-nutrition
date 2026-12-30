<script setup lang="ts">
import { computed } from 'vue'
import type { Visita } from '@/api/pazienti'
import { differenzeBia, puntiDaMostrare, puntiRxc, valoriBia } from '@/utils/bia'
import { conArticolo, dataPerEsteso, formattaDataBreve } from '@/utils/data'
import { FileText } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import BiaGrafico from './BiaGrafico.vue'

// La BIA di una visita, nella sua pagina e in Panoramica: a sinistra lo spostamento nel tempo, a destra i valori dell'esame.
const props = defineProps<{
  visita: Visita
  visite: Visita[]
  /** In Panoramica: l'ultimo esame con i valori principali e il collegamento alla sua visita. */
  indirizzoVisita?: string
  /** Nella pagina della visita, con l'interruttore spento. */
  senzaDifferenze?: boolean
}>()

const valori = computed(() => valoriBia(props.visita))
const composizione = computed(() => valori.value.filter((v) => v.gruppo === 'composizione'))
const altri = computed(() => valori.value.filter((v) => v.gruppo === 'altro'))
/** Accanto al grafico c'è sempre qualcosa: senza composizione ci vanno gli altri valori, almeno resistenza e reattanza. */
const elenco = computed(() => (composizione.value.length ? composizione.value : altri.value))
const inFondo = computed(() => (!props.indirizzoVisita && composizione.value.length ? altri.value : []))

/** Solo nella pagina della visita: l'esame prima di questo, che può non essere della visita subito prima. */
const precedente = computed(() => {
  if (props.indirizzoVisita || props.senzaDifferenze) return undefined
  const aperta = props.visite.findIndex((v) => v.id === props.visita.id)
  return props.visite.slice(0, Math.max(aperta, 0)).findLast((v) => v.bia)
})
const differenze = computed(() => (precedente.value ? differenzeBia(props.visita, precedente.value) : {}))
const daQuando = computed(() => {
  const prima = precedente.value?.dataVisita
  if (prima === props.visita.dataVisita) return 'dall\'esame prima'
  return prima && conArticolo('dal', formattaDataBreve(prima, prima.slice(0, 4) !== props.visita.dataVisita.slice(0, 4)))
})
const origine = computed(() => {
  if (props.indirizzoVisita) return `Ultimo esame, visita ${conArticolo('del', dataPerEsteso(props.visita.dataVisita))}`
  const bia = props.visita.bia
  if (bia?.origine !== 'CSV') return 'Valori inseriti a mano'
  return bia.dataEsame ? `Esame BodyGram ${conArticolo('del', dataPerEsteso(bia.dataEsame))}` : 'Esame BodyGram'
})
const quanti = computed(() => puntiDaMostrare(puntiRxc(props.visite), props.visita.id).length)
</script>

<template>
  <section class="@container" data-test="visita-bia" aria-labelledby="titolo-bia">
    <div class="flex items-start justify-between gap-3">
      <div>
        <component :is="indirizzoVisita ? 'h3' : 'h2'" id="titolo-bia" class="font-heading text-(--fg)" :class="indirizzoVisita ? 'text-base' : 'text-lg'">Bioimpedenziometria (BIA)</component>
        <p class="text-xs text-(--fg3)">{{ origine }}</p>
      </div>
      <Button v-if="indirizzoVisita" as-child variant="neutral" size="sm">
        <router-link :to="indirizzoVisita"><FileText /> Apri visita</router-link>
      </Button>
    </div>

    <div class="mt-4 grid gap-x-9 gap-y-6 @min-[42rem]:grid-cols-[1.05fr_1fr]">
      <div class="min-w-0">
        <component :is="indirizzoVisita ? 'h4' : 'h3'" :class="indirizzoVisita ? 'text-sm font-semibold text-(--fg)' : 'font-heading text-base text-(--fg)'">{{ quanti > 1 ? 'Resistenza e reattanza nel tempo' : 'Resistenza e reattanza' }}</component>
        <p class="mb-3 text-xs text-(--fg3)">
          {{ quanti > 1 ? `Divise per l’altezza, ${quanti} esami${indirizzoVisita ? '' : ' fino a questa visita'}.` : 'Divise per l’altezza.' }}
        </p>
        <BiaGrafico :visite="visite" :visita-id="visita.id" :senza-differenze="senzaDifferenze" />
      </div>

      <div class="min-w-0">
        <p v-if="daQuando && Object.keys(differenze).length" class="mb-3 text-xs text-(--fg3)" data-test="bia-confronto">Sotto ogni valore, la differenza {{ daQuando }}</p>
        <dl class="divide-y divide-(--div) text-sm">
          <!-- A sinistra che cos'è e in proporzione a che cosa, a destra quanto vale e di quanto è cambiato. -->
          <div v-for="v in elenco" :key="v.chiave" class="grid grid-cols-[minmax(0,1fr)_auto] items-baseline gap-x-4 py-2.5 first:pt-0">
            <dt class="text-(--fg2)">{{ v.etichetta }}</dt>
            <dd class="text-right font-semibold whitespace-nowrap tabular-nums text-(--fg)">{{ v.valore }}</dd>
            <dd v-if="v.perc" class="col-start-1 text-xs tabular-nums text-(--fg3)">{{ v.perc }}</dd>
            <dd v-if="differenze[v.chiave]" class="col-start-2 text-right text-xs whitespace-nowrap tabular-nums text-(--fg2)" data-test="bia-differenza">{{ differenze[v.chiave] }}</dd>
          </div>
        </dl>
      </div>
    </div>

    <dl v-if="inFondo.length" class="mt-5 grid gap-x-9 gap-y-2.5 border-t border-(--div) pt-4 text-sm @min-[36rem]:grid-cols-2 @min-[58rem]:grid-cols-3">
      <div v-for="v in inFondo" :key="v.chiave" class="grid grid-cols-[minmax(0,1fr)_auto] content-start items-baseline gap-x-3">
        <dt class="text-(--fg2)">{{ v.etichetta }}</dt>
        <dd class="text-right font-semibold whitespace-nowrap tabular-nums text-(--fg)">{{ v.valore }}</dd>
        <dd v-if="differenze[v.chiave]" class="col-start-2 text-right text-xs whitespace-nowrap tabular-nums text-(--fg2)" data-test="bia-differenza">{{ differenze[v.chiave] }}</dd>
      </div>
    </dl>
  </section>
</template>
