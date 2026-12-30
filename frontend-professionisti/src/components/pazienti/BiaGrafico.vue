<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useElementSize } from '@vueuse/core'
import type { Visita } from '@/api/pazienti'
import { suAnniDiversi } from '@/utils/andamento'
import { puntiDaMostrare, puntiRxc, scalaRxc, tacche } from '@/utils/bia'
import { conArticolo, formattaDataBreve, formattaDataItalianaConMese, isoATimestamp } from '@/utils/data'
import { formattaNumero } from '@/utils/visita'
import { Button } from '@/components/ui/button'
import { ChevronLeft, ChevronRight } from '@lucide/vue'

// Resistenza e reattanza, divise per l'altezza, un punto per esame. Niente curve di riferimento né giudizi: si vede
// solo lo spostamento nel tempo. La linea si rinforza andando verso l'esame più recente.
const props = defineProps<{ visite: Visita[]; visitaId?: string; senzaDifferenze?: boolean }>()

const ALTEZZA = 300
const SINISTRA = 34
const DESTRA = 14
const ALTO = 24
const BASSO = 44

const { width } = useElementSize(useTemplateRef<HTMLElement>('area'))
const larghezza = computed(() => width.value || 480)

const scelti = computed(() => puntiDaMostrare(puntiRxc(props.visite), props.visitaId))
const scala = computed(() => scalaRxc(scelti.value))
const px = (v: number) => SINISTRA + ((v - scala.value.x[0]) / (scala.value.x[1] - scala.value.x[0])) * (larghezza.value - SINISTRA - DESTRA)
const py = (v: number) => ALTO + ((scala.value.y[1] - v) / (scala.value.y[1] - scala.value.y[0])) * (ALTEZZA - ALTO - BASSO)

const punti = computed(() => scelti.value.map((p) => ({ ...p, x: px(p.rh), y: py(p.xh) })))
const conAnno = computed(() => suAnniDiversi(scelti.value.map((p) => isoATimestamp(p.data))))
const griglia = computed(() => ({
  x: tacche(scala.value.x).map((v) => ({ v, px: px(v) })),
  y: tacche(scala.value.y).map((v) => ({ v, py: py(v) })),
}))

/** Date solo sul primo e sull'ultimo punto, dal lato opposto alla linea; la prima sparisce se toccherebbe l'altra. */
const date = computed(() => {
  const lista = punti.value
  const etichetta = (i: number, vicino: number) => {
    const p = lista[i]!
    const sotto = !!lista[vicino] && lista[vicino]!.y < p.y
    return { x: p.x, y: p.y + (sotto ? 24 : -14), testo: formattaDataBreve(p.data, conAnno.value), ultimo: i === lista.length - 1 }
  }
  const ultima = etichetta(lista.length - 1, lista.length - 2)
  if (lista.length < 2) return [ultima]
  const prima = etichetta(0, 1)
  const siToccano = Math.abs(prima.x - ultima.x) < (conAnno.value ? 66 : 48) && Math.abs(prima.y - ultima.y) < 18
  return siToccano ? [ultima] : [prima, ultima]
})

/** Un tratto per ogni coppia di esami: da sottile e tenue a spesso e pieno, per leggere da dove si è partiti. */
const tratti = computed(() => punti.value.slice(1).map((p, i, tutti) => {
  const quanto = tutti.length > 1 ? i / (tutti.length - 1) : 1
  return { id: p.visitaId, da: punti.value[i]!, a: p, spessore: 2 + 2 * quanto, opacita: 0.45 + 0.55 * quanto }
}))

/** Esame scelto con le frecce o toccando il punto; il mouse sopra un punto lo mostra solo finché ci resta. */
const scelto = ref<string | null>(null)
const sorvolato = ref<string | null>(null)
const indice = computed(() => {
  const trovato = punti.value.findIndex((p) => p.visitaId === (sorvolato.value ?? scelto.value))
  return trovato < 0 ? punti.value.length - 1 : trovato
})
const letto = computed(() => punti.value[indice.value])
const precedente = computed(() => (props.senzaDifferenze ? undefined : punti.value[indice.value - 1]))
const ultimo = computed(() => indice.value === punti.value.length - 1)
function vai(passo: number) {
  sorvolato.value = null
  scelto.value = punti.value[indice.value + passo]?.visitaId ?? scelto.value
}

const unDecimale = (n: number) => Number(n.toFixed(1))
/** Differenza dall'esame prima, tra i numeri come si leggono. */
function differenza(chiave: 'rh' | 'xh'): string | null {
  if (!precedente.value) return null
  const delta = unDecimale(unDecimale(letto.value![chiave]) - unDecimale(precedente.value[chiave]))
  return delta === 0 ? 'invariata' : `${delta > 0 ? '+' : '−'}${formattaNumero(Math.abs(delta), 1)}`
}
const misure = computed(() => (['rh', 'xh'] as const).map((chiave) => ({
  chiave, nome: chiave === 'rh' ? 'Rz/H' : 'Xc/H', valore: formattaNumero(letto.value![chiave], 1), differenza: differenza(chiave),
})))
const dataPerEsteso = (iso: string) => formattaDataItalianaConMese(iso).replace(/^0/, '')
const leggi = (p: { data: string; rh: number; xh: number }) =>
  `${dataPerEsteso(p.data)}: Rz/H ${formattaNumero(p.rh, 1)}, Xc/H ${formattaNumero(p.xh, 1)}`
</script>

<template>
  <figure v-if="letto" class="relative min-w-0" data-test="bia-grafico">
    <figcaption data-test="bia-letto">
      <div class="flex min-h-8 items-center gap-1">
        <!-- Le frecce arrivano anche agli esami con i punti sovrapposti. Ai due capi restano premibili, per non perdere il fuoco. -->
        <template v-if="punti.length > 1">
          <Button type="button" variant="ghost" size="icon-sm" class="-ml-1.5 aria-disabled:opacity-35" aria-label="Esame precedente" :aria-disabled="indice === 0" @click="vai(-1)"><ChevronLeft /></Button>
          <Button type="button" variant="ghost" size="icon-sm" class="aria-disabled:opacity-35" aria-label="Esame successivo" :aria-disabled="ultimo" @click="vai(1)"><ChevronRight /></Button>
        </template>
        <span class="text-sm font-semibold text-(--fg)" aria-live="polite">{{ dataPerEsteso(letto.data) }}<span class="sr-only">: {{ misure.map((m) => `${m.nome} ${m.valore}`).join(', ') }}</span></span>
        <span v-if="precedente" class="ml-auto text-right text-xs text-(--fg3)">differenze {{ precedente.data === letto.data ? 'dall\'esame prima' : conArticolo('dal', formattaDataBreve(precedente.data, conAnno)) }}</span>
      </div>
      <dl class="mt-1.5 mb-3 grid grid-cols-2 gap-x-4">
        <div v-for="m in misure" :key="m.chiave">
          <dt class="text-xs text-(--fg3)">{{ m.nome }}</dt>
          <dd class="flex flex-wrap items-baseline gap-x-1.5 tabular-nums">
            <span class="font-heading text-xl text-(--fg)">{{ m.valore }}</span>
            <span class="text-xs text-(--fg2)">Ω/m</span>
            <span v-if="m.differenza" class="text-xs font-semibold text-(--fg2)">{{ m.differenza }}</span>
          </dd>
        </div>
      </dl>
    </figcaption>
    <div ref="area">
      <svg :width="larghezza" :height="ALTEZZA" :viewBox="`0 0 ${larghezza} ${ALTEZZA}`" class="campo block max-w-full text-xs" aria-hidden="true" @mouseleave="sorvolato = null">
        <rect :x="SINISTRA" :y="ALTO" :width="larghezza - SINISTRA - DESTRA" :height="ALTEZZA - ALTO - BASSO" rx="10" fill="var(--campo)" />
        <g class="fill-(--fg3) tabular-nums">
          <template v-for="t in griglia.y" :key="t.v">
            <line :x1="SINISTRA" :x2="larghezza - DESTRA" :y1="t.py" :y2="t.py" stroke="var(--surf)" />
            <text :x="SINISTRA - 8" :y="t.py + 4" text-anchor="end">{{ t.v }}</text>
          </template>
          <template v-for="t in griglia.x" :key="t.v">
            <line :x1="t.px" :x2="t.px" :y1="ALTO" :y2="ALTEZZA - BASSO" stroke="var(--surf)" />
            <text :x="t.px" :y="ALTEZZA - BASSO + 18" text-anchor="middle">{{ t.v }}</text>
          </template>
          <text x="0" y="12">Xc/H (Ω/m)</text>
          <text :x="larghezza - DESTRA" :y="ALTEZZA - 6" text-anchor="end">Rz/H (Ω/m)</text>
        </g>
        <line v-for="t in tratti" :key="t.id" :x1="t.da.x" :y1="t.da.y" :x2="t.a.x" :y2="t.a.y" stroke="var(--green-d)" :stroke-width="t.spessore" :stroke-opacity="t.opacita" stroke-linecap="round" data-test="bia-tratto" />
        <circle
          v-for="(p, i) in punti"
          :key="p.visitaId"
          :cx="p.x"
          :cy="p.y"
          :r="i === punti.length - 1 ? 8 : 5"
          :fill="i === punti.length - 1 ? 'var(--lime)' : 'var(--surf)'"
          :stroke="i === punti.length - 1 ? 'var(--on-lime)' : 'var(--fg)'"
          stroke-width="2"
        />
        <circle v-if="!ultimo" :cx="letto.x" :cy="letto.y" r="13" fill="none" stroke="var(--green-d)" stroke-width="2" data-test="bia-indicato" />
        <text
          v-for="d in date"
          :key="d.testo + d.ultimo"
          :x="d.x"
          :y="d.y"
          text-anchor="middle"
          stroke="var(--campo)"
          stroke-width="4"
          paint-order="stroke"
          :class="d.ultimo ? 'fill-(--fg) font-bold' : 'fill-(--fg2) font-medium'"
        >{{ d.testo }}</text>
        <!-- Area più larga del punto, per prenderlo con il dito. -->
        <circle v-for="p in punti" :key="p.visitaId" :cx="p.x" :cy="p.y" r="16" fill="transparent" data-test="bia-punto" class="cursor-pointer" @mouseenter="sorvolato = p.visitaId" @click="scelto = p.visitaId" />
      </svg>
    </div>
    <ol class="sr-only" aria-label="Resistenza (Rz/H) e reattanza (Xc/H) divise per l’altezza, in ohm per metro">
      <li v-for="p in punti" :key="p.visitaId">{{ leggi(p) }}</li>
    </ol>
  </figure>
</template>

<style scoped>
.campo {
  --campo: color-mix(in srgb, var(--mint) 55%, var(--surf));
}
</style>
