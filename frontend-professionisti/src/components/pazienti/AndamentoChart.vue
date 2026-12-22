<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useElementSize } from '@vueuse/core'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { ChartContainer, type ChartConfig } from '@/components/ui/chart'
import { VisAxis, VisLine, VisScatter, VisXYContainer } from '@unovis/vue'
import { MAX_PUNTI_GRAFICO, diradaTick, distanzaMinimaTick, suAnniDiversi, type Andamento } from '@/utils/andamento'
import { formattaDataBreve, isoATimestamp } from '@/utils/data'
import { formattaNumero } from '@/utils/visita'

const props = withDefaults(
  defineProps<{
    titolo: string
    unita: string
    andamento: Andamento
    colore: string
    decimali?: number
  }>(),
  { decimali: 1 },
)

interface PuntoGrafico {
  /** Mezzanotte UTC della visita: coordinata numerica dell'asse x. */
  timestamp: number
  valore: number
}

/** Solo le ultime visite: `ultimo` e `delta` restano calcolati sull'intero storico. */
const datiGrafico = computed<PuntoGrafico[]>(() =>
  props.andamento.punti.slice(-MAX_PUNTI_GRAFICO).map((p) => ({
    timestamp: isoATimestamp(p.data),
    valore: p.valore,
  })),
)

const etichettaIntervallo = computed(() => {
  const n = datiGrafico.value.length
  return n === 1 ? 'Ultima visita' : `Ultime ${n} visite`
})

/**
 * Un tick per visita, sulle date reali, diradato se due visite sono troppo vicine (le etichette si
 * sovrapponevano). Etichette corte, "8 set"; l'anno solo se le visite mostrate stanno su anni diversi.
 */
const tuttiTimestamp = computed<number[]>(() => datiGrafico.value.map((p) => p.timestamp))
const conAnno = computed(() => suAnniDiversi(tuttiTimestamp.value))
const { width: larghezza } = useElementSize(useTemplateRef<HTMLElement>('grafico'))
const tickDate = computed<number[]>(() => diradaTick(tuttiTimestamp.value, distanzaMinimaTick(larghezza.value, conAnno.value)))

function formattaTick(tick: number | Date): string {
  return formattaDataBreve(tick instanceof Date ? tick.getTime() : tick, conAnno.value)
}

/** Il valore più recente è quello che si cerca: più grande e nel colore del testo principale. L'unità sta nel titolo. */
// Confronto per data e non per identità: Unovis passa agli accessor copie dei dati.
function eUltimo(d: PuntoGrafico): boolean {
  return d.timestamp === datiGrafico.value[datiGrafico.value.length - 1]?.timestamp
}
function etichettaPunto(d: PuntoGrafico): string {
  return formattaNumero(d.valore, props.decimali)
}
const colorePunto = (d: PuntoGrafico) => (eUltimo(d) ? 'var(--fg)' : 'var(--fg3)')
const dimensionePunto = (d: PuntoGrafico) => (eUltimo(d) ? 10 : 7)

const chartConfig = computed<ChartConfig>(() => ({
  valore: { label: props.titolo, color: props.colore },
}))

</script>

<template>
  <Card class="rounded-2xl shadow-(--elev)">
    <CardHeader>
      <CardTitle class="flex items-baseline justify-between gap-2 text-sm font-semibold text-(--fg2)">
        <span>{{ titolo }}<span v-if="unita" class="ml-1 text-xs font-normal text-(--fg3)">({{ unita }})</span></span>
        <span v-if="andamento.punti.length > 0" class="text-[10px] font-medium normal-case tracking-normal text-(--fg4)">
          {{ etichettaIntervallo }}
        </span>
      </CardTitle>
    </CardHeader>
    <CardContent>
      <div v-if="andamento.punti.length === 0" class="text-sm text-(--fg3)">Dati non disponibili</div>
      <template v-else>
        <!-- Un valore su ogni punto, l'ultimo in evidenza: la variazione rispetto alla visita precedente è negli indicatori in alto. -->
        <ChartContainer
          ref="grafico"
          :config="chartConfig"
          class="h-40 aspect-auto [--vis-scatter-point-label-text-font-size:11px] [--vis-scatter-point-label-text-font-weight:600]"
        >
          <VisXYContainer :data="datiGrafico" :margin="{ left: 28, right: 28, top: 22 }">
            <VisLine :x="(d: PuntoGrafico) => d.timestamp" :y="(d: PuntoGrafico) => d.valore" :color="colore" />
            <VisScatter
              :x="(d: PuntoGrafico) => d.timestamp"
              :y="(d: PuntoGrafico) => d.valore"
              :color="colore"
              :size="dimensionePunto"
              :label="etichettaPunto"
              :label-color="colorePunto"
              label-position="top"
            />
            <VisAxis
              type="x"
              :tick-values="tickDate"
              :tick-format="formattaTick"
              :grid-line="false"
              :tick-line="false"
            />
          </VisXYContainer>
        </ChartContainer>
      </template>
    </CardContent>
  </Card>
</template>
