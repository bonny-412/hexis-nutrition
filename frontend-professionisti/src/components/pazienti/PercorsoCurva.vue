<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useElementSize } from '@vueuse/core'
import type { PianoAlimentareRigaLista } from '@/api/pianiAlimentari'
import { MAX_PUNTI_GRAFICO, suAnniDiversi, type Andamento } from '@/utils/andamento'
import { conArticolo, formattaDataBreve, formattaDataItalianaConMese, isoATimestamp, timestampAIso } from '@/utils/data'
import { formattaNumero } from '@/utils/visita'

// Una misura nel tempo dentro la fascia del paziente: le ultime visite, oggi, la prossima visita e, sotto lo
// stesso asse, i piani alimentari. Le distanze sono quelle vere.
const props = defineProps<{
  /** Nome della misura per la didascalia, es. "Peso". */
  nome: string
  /** Unità per esteso nella didascalia, es. "in kg"; vuota per il BMI. */
  inUnita: string
  andamento: Andamento
  decimali: number
  piani: PianoAlimentareRigaLista[]
  pazienteId: string
  /** `YYYY-MM-DD`. */
  prossimaVisita: string | null
  oggi: string
}>()

const GIORNO_MS = 24 * 60 * 60 * 1000
/** Altezza dell'area della curva e fascia in alto per la targhetta «Oggi» e i valori, in px. */
const ALTEZZA_PX = 132
const MARGINE_ALTO_PX = 44
const MARGINE_BASSO_PX = 26
/** Distanza minima tra i centri di due etichette perché non si tocchino, in px. */
const DISTANZA_VALORI_PX = 46
const DISTANZA_DATE_PX = 54
const DISTANZA_DATE_ANNO_PX = 78

const { width: larghezza } = useElementSize(useTemplateRef<HTMLElement>('area'))

const visite = computed(() => props.andamento.punti.slice(-MAX_PUNTI_GRAFICO).map((p) => ({ ...p, t: isoATimestamp(p.data) })))

/** Un piano finisce alla sua data di fine o, se prima, quando inizia il successivo. */
const periodi = computed(() => {
  const ordinati = props.piani.filter((p) => p.stato !== 'BOZZA').sort((a, b) => a.dataInizio.localeCompare(b.dataInizio))
  return ordinati.flatMap((piano, i) => {
    const fine = [piano.dataFine, ordinati[i + 1]?.dataInizio].filter((d): d is string => !!d).sort()[0]
    // Concluso senza una fine nota (dati vecchi): non si inventa una durata.
    if (!fine && piano.stato === 'CONCLUSO') return []
    return [{ piano, da: isoATimestamp(piano.dataInizio), a: fine ? isoATimestamp(fine) : Infinity }]
  })
})

/**
 * Dalla prima visita mostrata fino all'ultima cosa in programma, ma il futuro non occupa mai più spazio delle
 * visite (o 60 giorni): un piano lungo un anno, o un paziente fermo da due, schiaccerebbe la curva in un angolo.
 */
const asse = computed(() => {
  const da = visite.value[0].t
  const ultima = visite.value[visite.value.length - 1].t
  const limite = ultima + Math.max(ultima - da, 60 * GIORNO_MS)
  const finePiani = periodi.value.map((p) => p.a).filter(Number.isFinite)
  const futuro = [isoATimestamp(props.oggi), ...(props.prossimaVisita ? [isoATimestamp(props.prossimaVisita)] : [])].filter((t) => t <= limite)
  const a = Math.max(ultima, ...futuro, ...finePiani.map((t) => Math.min(t, limite)))
  return { da, a: Math.max(a, da + GIORNO_MS) }
})

function percento(t: number): number {
  return ((t - asse.value.da) * 100) / (asse.value.a - asse.value.da)
}

/** Gli estremi della curva: il massimo e il minimo più recenti. */
const estremi = computed(() => {
  const dallUltima = [...visite.value].reverse()
  const valori = dallUltima.map((v) => v.valore)
  return [dallUltima[valori.indexOf(Math.max(...valori))].t, dallUltima[valori.indexOf(Math.min(...valori))].t]
})

const punti = computed(() => {
  const valori = visite.value.map((v) => v.valore)
  const min = Math.min(...valori)
  const max = Math.max(...valori)
  const alto = ALTEZZA_PX - MARGINE_ALTO_PX - MARGINE_BASSO_PX
  const lista = visite.value.map((v) => ({
    ...v,
    x: percento(v.t),
    y: MARGINE_ALTO_PX + (max === min ? alto / 2 : ((max - v.valore) / (max - min)) * alto),
    testo: formattaNumero(v.valore, props.decimali),
    conValore: false,
  }))
  // In ordine di importanza: ultimo, primo, massimo, minimo, poi gli altri dal più recente, solo dove c'è posto.
  const alti = estremi.value.map((t) => lista.find((p) => p.t === t)!)
  for (const p of [lista[lista.length - 1], lista[0], ...alti, ...[...lista].reverse()]) {
    p.conValore ||= lista.every((q) => !q.conValore || (Math.abs(q.x - p.x) * larghezza.value) / 100 >= DISTANZA_VALORI_PX)
  }
  return lista
})
const ultimo = computed(() => punti.value[punti.value.length - 1])
const linea = computed(() => punti.value.map((p) => `${p.x},${p.y}`).join(' '))
const riempimento = computed(() => `${punti.value[0].x},${ALTEZZA_PX} ${linea.value} ${ultimo.value.x},${ALTEZZA_PX}`)

const xOggi = computed(() => {
  const t = isoATimestamp(props.oggi)
  return t >= asse.value.da && t <= asse.value.a ? percento(t) : null
})
const prossima = computed(() => {
  if (!props.prossimaVisita) return null
  const t = isoATimestamp(props.prossimaVisita)
  return t > ultimo.value.t && t <= asse.value.a ? { t, x: percento(t) } : null
})

const nastri = computed(() =>
  periodi.value.flatMap(({ piano, da, a }) => {
    const inizio = Math.max(da, asse.value.da)
    const fine = Math.min(a, asse.value.a)
    if (fine <= inizio) return []
    const dal = conArticolo('dal', formattaDataItalianaConMese(piano.dataInizio))
    const periodo = Number.isFinite(a) ? `${dal} ${conArticolo('al', formattaDataItalianaConMese(timestampAIso(a)))}` : dal
    return [{
      piano,
      attivo: piano.stato === 'ATTIVO',
      etichetta: `${piano.stato === 'ATTIVO' ? 'Piano attivo' : 'Piano concluso'}: ${piano.nome}, ${periodo}`,
      // Il bordo resta aperto dove il piano continua fuori dall'asse.
      tagliato: { sinistra: da < asse.value.da, destra: a > asse.value.a },
      stile: { left: `${percento(inizio)}%`, width: `${percento(fine) - percento(inizio)}%` },
    }]
  }),
)

/** Date sotto l'asse, in ordine di importanza: chi non ha posto accanto alle precedenti non compare. */
const date = computed(() => {
  const v = visite.value.map((p) => p.t)
  const attivo = periodi.value.find((p) => p.piano.stato === 'ATTIVO')
  const candidate = [v[v.length - 1], v[0], prossima.value?.t, attivo?.a, ...estremi.value, ...v.slice(1, -1).reverse()].filter(
    (t): t is number => t !== undefined && t >= asse.value.da && t <= asse.value.a,
  )
  // Anche un'ultima visita di anni fa va datata per intero: «1 mar» si leggerebbe come quest'anno.
  const conAnno = suAnniDiversi([v[0], v[v.length - 1], ...(v[v.length - 1] < isoATimestamp(props.oggi) - 365 * GIORNO_MS ? [isoATimestamp(props.oggi)] : [])])
  const minima = conAnno ? DISTANZA_DATE_ANNO_PX : DISTANZA_DATE_PX
  const tenute: { t: number; x: number; testo: string }[] = []
  for (const t of candidate) {
    const x = percento(t)
    if (tenute.some((d) => (Math.abs(d.x - x) * larghezza.value) / 100 < minima)) continue
    // Quasi sotto la linea di oggi si leggerebbe come la data di oggi.
    const accantoAOggi = t === prossima.value?.t && xOggi.value !== null && (Math.abs(xOggi.value - x) * larghezza.value) / 100 < minima / 2
    tenute.push({ t, x, testo: accantoAOggi ? `visita ${formattaDataBreve(t, conAnno)}` : formattaDataBreve(t, conAnno) })
  }
  return tenute
})

const descrizione = computed(() => `${props.nome}${props.inUnita ? ` ${props.inUnita}` : ''}, ultime ${visite.value.length} visite`)
</script>

<template>
  <div data-test="percorso-curva">
    <!-- I margini laterali tengono dentro la fascia le etichette del primo e dell'ultimo punto. -->
    <div class="mx-6">
      <div ref="area" class="relative" :style="{ height: `${ALTEZZA_PX}px` }">
        <div v-if="xOggi !== null" class="absolute inset-y-0 -ml-px w-0.5 bg-(--lime)" :style="{ left: `${xOggi}%` }" aria-hidden="true" data-test="percorso-oggi">
          <span class="absolute top-0 left-1/2 -translate-x-1/2 rounded bg-(--lime) px-1.5 text-xs leading-4.5 font-semibold text-(--on-lime)">Oggi</span>
        </div>

        <svg class="absolute inset-0 size-full overflow-visible" :viewBox="`0 0 100 ${ALTEZZA_PX}`" preserveAspectRatio="none" aria-hidden="true">
          <polygon :points="riempimento" fill="var(--on-hero)" fill-opacity="0.14" />
          <polyline :points="linea" fill="none" stroke="var(--on-hero)" stroke-width="2" stroke-linejoin="round" vector-effect="non-scaling-stroke" />
          <line v-if="prossima" :x1="ultimo.x" :x2="prossima.x" :y1="ultimo.y" :y2="ultimo.y" stroke="var(--on-hero)" stroke-width="2" stroke-dasharray="4 4" vector-effect="non-scaling-stroke" />
        </svg>

        <ol :aria-label="descrizione">
          <li v-for="(p, i) in punti" :key="i" class="absolute" :style="{ left: `${p.x}%`, top: `${p.y}px` }" :title="`${formattaDataItalianaConMese(p.data)}: ${p.testo}`">
            <span class="sr-only">{{ formattaDataItalianaConMese(p.data) }}: {{ p.testo }}</span>
            <span class="absolute size-2.5 -translate-1/2 rounded-full bg-(--on-hero)" aria-hidden="true" />
            <span v-if="p.conValore" class="absolute bottom-2 -translate-x-1/2 rounded bg-(--hero) px-1 text-xs font-semibold text-(--on-hero) tabular-nums" aria-hidden="true">{{ p.testo }}</span>
          </li>
        </ol>
        <span
          v-if="prossima"
          class="absolute size-3 -translate-1/2 rounded-full border-2 border-(--on-hero) bg-(--hero)"
          :style="{ left: `${prossima.x}%`, top: `${ultimo.y}px` }"
          :title="`Prossima visita: ${formattaDataItalianaConMese(prossimaVisita!)}`"
          data-test="percorso-prossima-visita"
        />
      </div>

      <ul v-if="nastri.length" class="relative mt-1 h-6 pointer-coarse:h-(--comando)" aria-label="Piani alimentari" data-test="percorso-piani">
        <li v-for="n in nastri" :key="n.piano.id" class="@container absolute inset-y-0 px-px" :style="n.stile">
          <router-link
            :to="`/piani-alimentari/${n.piano.id}?pazienteId=${pazienteId}`"
            :aria-label="n.etichetta"
            :title="n.etichetta"
            class="flex size-full items-center overflow-hidden rounded-md border text-xs text-(--on-hero) transition-colors outline-none focus-visible:ring-2 focus-visible:ring-(--lime) @min-[3rem]:px-2"
            :class="[
              n.attivo ? 'border-(--hero-d) bg-(--hero-d) font-semibold hover:border-(--on-hero)' : 'border-(--on-hero)/45 hover:bg-white/15',
              n.tagliato.sinistra && 'rounded-l-none border-l-0',
              n.tagliato.destra && 'rounded-r-none border-r-0',
            ]"
          >
            <span class="hidden truncate @min-[3rem]:block">{{ n.piano.nome }}</span>
          </router-link>
        </li>
      </ul>

      <div class="relative mt-1.5 h-4 text-xs leading-4 whitespace-nowrap text-(--on-hero-2) tabular-nums" aria-hidden="true">
        <span v-for="d in date" :key="d.t" class="absolute -translate-x-1/2" :style="{ left: `${d.x}%` }">{{ d.testo }}</span>
      </div>
    </div>
    <p class="mt-2.5 text-xs text-(--on-hero-2)">{{ descrizione }}.<template v-if="nastri.length"> Sotto la curva, i piani alimentari.</template></p>
  </div>
</template>
