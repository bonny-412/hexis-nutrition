<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Visita } from '@/api/pazienti'
import { Label } from '@/components/ui/label'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { ETICHETTE_CIRCONFERENZE, ETICHETTE_OBIETTIVO, formattaNumero } from '@/utils/visita'
import { MISURE_BIA, massaGrassaPerc, suffissoUnita } from '@/utils/bia'
import { conArticolo, formattaDataBreve, formattaDataItalianaConMese } from '@/utils/data'
import { Button } from '@/components/ui/button'
import { Switch } from '@/components/ui/switch'
import StatoVuoto from '@/components/StatoVuoto.vue'
import { ClipboardPlus, GitCompareArrows } from '@lucide/vue'

const props = defineProps<{
  visite: Visita[]
  /** Per il pulsante "Nuova visita" dello stato vuoto: senza (o con paziente archiviato) il pulsante non compare. */
  pazienteId?: string
  archiviato?: boolean
}>()

// Si parte dalle ultime due visite: è il confronto che serve in visita. La prima resta nel menu.
const idxA = ref(Math.max(props.visite.length - 2, 0))
const idxB = ref(Math.max(props.visite.length - 1, 0))

watch(
  () => props.visite.length,
  (lunghezza) => {
    idxA.value = Math.max(lunghezza - 2, 0)
    idxB.value = Math.max(lunghezza - 1, 0)
  },
)

// «Prima» è sempre la più vecchia: scegliendo le date al contrario, le due visite si scambiano.
watch([idxA, idxB], ([a, b]) => {
  if (a > b) [idxA.value, idxB.value] = [b, a]
})

const visitaA = computed<Visita | undefined>(() => props.visite[idxA.value])
const visitaB = computed<Visita | undefined>(() => props.visite[idxB.value])

interface Riga {
  label: string
  a: number | null
  b: number | null
  unita: string
  /** Cifre decimali per la visualizzazione: default 2 (peso, plicometria, circonferenze), il BMI passa 1. */
  decimali?: number
}

const righePeso = computed<Riga[]>(() => [
  { label: 'Peso', a: visitaA.value?.pesoKg ?? null, b: visitaB.value?.pesoKg ?? null, unita: 'kg' },
  { label: 'BMI', a: visitaA.value?.bmi ?? null, b: visitaB.value?.bmi ?? null, unita: '', decimali: 1 },
])

const rigaObiettivo = computed(() => ({
  a: visitaA.value ? ETICHETTE_OBIETTIVO[visitaA.value.obiettivo] : '—',
  b: visitaB.value ? ETICHETTE_OBIETTIVO[visitaB.value.obiettivo] : '—',
  invariato: visitaA.value?.obiettivo === visitaB.value?.obiettivo,
}))

const righePlicometria = computed<Riga[]>(() => [
  { label: '% Massa grassa', a: visitaA.value?.plicometria?.percentualeGrassoCorporeo ?? null, b: visitaB.value?.plicometria?.percentualeGrassoCorporeo ?? null, unita: '%' },
  { label: 'Massa grassa', a: visitaA.value?.plicometria?.massaGrassaKg ?? null, b: visitaB.value?.plicometria?.massaGrassaKg ?? null, unita: 'kg' },
  { label: 'Massa magra', a: visitaA.value?.plicometria?.massaMagraKg ?? null, b: visitaB.value?.plicometria?.massaMagraKg ?? null, unita: 'kg' },
  { label: 'FMI', a: visitaA.value?.plicometria?.fmi ?? null, b: visitaB.value?.plicometria?.fmi ?? null, unita: '' },
  { label: 'FFMI', a: visitaA.value?.plicometria?.ffmi ?? null, b: visitaB.value?.plicometria?.ffmi ?? null, unita: '' },
])

// Solo le circonferenze misurate in almeno una delle due visite: una riga vuota in entrambe non dice nulla.
// Un decimale, come nelle card Circonferenze della scheda.
const righeCirconferenze = computed<Riga[]>(() =>
  (Object.keys(ETICHETTE_CIRCONFERENZE) as Array<keyof Visita['circonferenze']>)
    .map((chiave) => ({
      label: ETICHETTE_CIRCONFERENZE[chiave],
      a: visitaA.value?.circonferenze[chiave] ?? null,
      b: visitaB.value?.circonferenze[chiave] ?? null,
      unita: 'cm',
      decimali: 1,
    }))
    .filter((r) => r.a !== null || r.b !== null),
)

const righeBia = computed<Riga[]>(() => {
  const a = visitaA.value
  const b = visitaB.value
  return [
    { label: '% Massa grassa', a: a ? massaGrassaPerc(a, 'BIA') : null, b: b ? massaGrassaPerc(b, 'BIA') : null, unita: '%', decimali: 1 },
    ...MISURE_BIA.map(({ etichetta, unita, decimali, leggi }) => ({
      // L'unità è già in ogni cella; quella del CHI è troppo lunga da ripetere e resta nel nome.
      label: unita === 'mg/24h/m' ? `${etichetta} (${unita})` : etichetta,
      a: a?.bia ? leggi(a.bia) : null,
      b: b?.bia ? leggi(b.bia) : null,
      unita: unita === 'mg/24h/m' ? '' : unita,
      decimali,
    })),
  ].filter((r) => r.a !== null || r.b !== null)
})

interface RigaConfronto extends Riga {
  variazione: number | null
  /** Variazione in % del valore di partenza: la scala delle barre. */
  relativa: number | null
}

function conVariazione(righe: Riga[]): RigaConfronto[] {
  return righe.map((r) => {
    const variazione = r.a !== null && r.b !== null ? +(r.b - r.a).toFixed(r.decimali ?? 2) : null
    return {
      ...r,
      variazione,
      relativa: variazione !== null && r.a ? (variazione / r.a) * 100 : null,
    }
  })
}

const sezioni = computed(() => {
  const plicometria = visitaA.value?.plicometria || visitaB.value?.plicometria ? righePlicometria.value : []
  return [
    { titolo: null, righe: conVariazione(righePeso.value) },
    { titolo: 'Plicometria', righe: conVariazione(plicometria) },
    { titolo: 'BIA', righe: conVariazione(righeBia.value) },
    { titolo: 'Circonferenze', righe: conVariazione(righeCirconferenze.value) },
  ].filter((s) => s.righe.length > 0)
})

/** Spento: in tabella solo ciò che è cambiato, il resto in una riga sotto ogni gruppo (con la BIA le righe arrivano a 35). */
const mostraTutto = ref(false)

const quando = (visita: Visita, altra: Visita) =>
  `Solo nella visita ${conArticolo('del', formattaDataBreve(visita.dataVisita, visita.dataVisita.slice(0, 4) !== altra.dataVisita.slice(0, 4)))}`

/** Ciò che in ogni gruppo non ha una differenza da mostrare, con il suo valore: non si perde nulla. */
const gruppi = computed(() =>
  sezioni.value.map((s) => {
    const voci = (righe: Riga[]) => righe.map((r) => ({ nome: r.label, valore: formattaCella(r.b ?? r.a, r.unita, r.decimali) }))
    const invariati = voci(s.righe.filter((r) => r.variazione === 0))
    if (!s.titolo && rigaObiettivo.value.invariato) invariati.unshift({ nome: 'Obiettivo', valore: rigaObiettivo.value.b })
    return {
      ...s,
      visibili: mostraTutto.value ? s.righe : s.righe.filter((r) => r.variazione),
      raccolte: [
        { chiave: 'invariati', titolo: invariati.length === 1 ? 'Invariato' : 'Invariati', voci: invariati },
        { chiave: 'solo-prima', titolo: quando(visitaA.value!, visitaB.value!), voci: voci(s.righe.filter((r) => r.a !== null && r.b === null)) },
        { chiave: 'solo-dopo', titolo: quando(visitaB.value!, visitaA.value!), voci: voci(s.righe.filter((r) => r.a === null && r.b !== null)) },
      ].filter((x) => x.voci.length > 0),
    }
  }),
)
const daRaccogliere = computed(() => gruppi.value.some((g) => g.raccolte.length > 0))
const cambiati = computed(() => sezioni.value.some((s) => s.righe.some((r) => r.variazione)))

/**
 * Una scala sola per tutte le barre: kg, cm e indici non si confrontano tra loro, le loro variazioni in % sì.
 * Il fondo scala non scende sotto il 5%, altrimenti tra due visite quasi uguali mezzo chilo riempirebbe la barra.
 */
const FONDO_SCALA_MINIMO = 5
const fondoScala = computed(() =>
  Math.max(FONDO_SCALA_MINIMO, ...sezioni.value.flatMap((s) => s.righe.map((r) => Math.abs(r.relativa ?? 0)))),
)

/** La barra parte dallo zero, al centro: a sinistra se il valore è sceso, a destra se è salito. */
function stileBarra(relativa: number): Record<string, string> {
  const larghezza = `${(Math.abs(relativa) / fondoScala.value) * 50}%`
  return relativa < 0 ? { right: '50%', width: larghezza } : { left: '50%', width: larghezza }
}

function formattaCella(valore: number | null, unita: string, decimali?: number): string {
  return valore === null ? '—' : `${formattaNumero(valore, decimali)}${suffissoUnita(unita)}`
}

function formattaVariazione(variazione: number | null, unita: string, decimali?: number): string {
  if (variazione === null) return '—'
  if (variazione === 0) return 'invariato'
  const segno = variazione > 0 ? '+' : '−'
  // La differenza tra due percentuali è in punti, come nella fascia in alto.
  return `${segno}${formattaNumero(Math.abs(variazione), decimali)}${unita === '%' ? ' pt' : suffissoUnita(unita)}`
}
</script>

<template>
  <div v-if="visite.length < 2" class="rounded-2xl border border-(--bd) bg-(--surf)">
    <StatoVuoto
      livello="h4"
      :icona="GitCompareArrows"
      titolo="Nessun confronto disponibile"
      testo="Servono almeno due visite per confrontare i progressi."
    >
      <Button v-if="pazienteId && !archiviato" as-child>
        <router-link :to="`/pazienti/${pazienteId}/visite/nuova`" data-test="confronto-nuova-visita">
          <ClipboardPlus :size="16" /> Nuova visita
        </router-link>
      </Button>
    </StatoVuoto>
  </div>

  <div v-else class="space-y-5">
    <div class="flex flex-wrap items-end gap-4">
      <label class="flex flex-col gap-1.5">
        <Label class="text-[13px] font-medium text-(--fg2)">Prima</Label>
        <NativeSelect v-model="idxA" class="[&_select]:bg-(--surf)">
          <NativeSelectOption v-for="(v, i) in visite" :key="v.id" :value="i">{{ formattaDataItalianaConMese(v.dataVisita) }}</NativeSelectOption>
        </NativeSelect>
      </label>
      <span class="mb-1.5 text-(--fg3)">→</span>
      <label class="flex flex-col gap-1.5">
        <Label class="text-[13px] font-medium text-(--fg2)">Dopo</Label>
        <NativeSelect v-model="idxB" class="[&_select]:bg-(--surf)">
          <NativeSelectOption v-for="(v, i) in visite" :key="v.id" :value="i">{{ formattaDataItalianaConMese(v.dataVisita) }}</NativeSelectOption>
        </NativeSelect>
      </label>
      <div v-if="daRaccogliere" class="flex h-9 items-center gap-2 sm:ml-auto">
        <Switch id="confronto-mostra-tutto" v-model="mostraTutto" />
        <Label for="confronto-mostra-tutto" class="text-[13px] font-medium whitespace-nowrap text-(--fg2)">Mostra tutto</Label>
      </div>
    </div>

    <p v-if="!cambiati && rigaObiettivo.invariato" class="text-sm text-(--fg2)">Nessun valore è cambiato tra queste due visite.</p>

    <div class="overflow-clip rounded-2xl border border-(--bd) bg-(--surf)">
      <div>
        <!-- Da mobile celle più strette: visita B e variazione devono stare nello schermo, sono il confronto. -->
        <table class="w-full border-collapse text-sm max-sm:text-xs max-sm:[&_td]:px-1.5 max-sm:[&_th]:px-1.5">
          <!-- Le due date restano in vista mentre si scorre: -top-4 è il margine di <main> in AppShell. -->
          <thead class="sticky -top-4 z-10 shadow-[0_1px_0_var(--bd)]">
            <tr class="bg-(--soft) text-xs font-semibold text-(--fg3)">
              <th class="px-5 py-3 text-left">Parametro</th>
              <th class="px-3 py-3 text-right">{{ formattaDataItalianaConMese(visitaA!.dataVisita) }}</th>
              <th class="px-3 py-3 text-right">{{ formattaDataItalianaConMese(visitaB!.dataVisita) }}</th>
              <th class="px-5 py-3 text-right sm:w-1/2">
                <div class="flex items-center gap-4">
                  <!-- Sopra le due metà delle barre: da che parte sta il calo e da che parte l'aumento. -->
                  <span class="hidden flex-1 grid-cols-2 font-normal sm:grid" aria-hidden="true"><span class="pr-2 text-right">In calo</span><span class="pl-2 text-left">In aumento</span></span>
                  <span class="ml-auto sm:w-20">Variazione</span>
                </div>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="mostraTutto || !rigaObiettivo.invariato" class="border-t" data-test="confronto-riga">
              <td class="px-5 py-2.5 font-semibold text-(--fg2)">Obiettivo</td>
              <td class="px-3 py-2.5 text-right">{{ rigaObiettivo.a }}</td>
              <td class="px-3 py-2.5 text-right">{{ rigaObiettivo.b }}</td>
              <td class="px-5 py-2.5 text-right" :class="rigaObiettivo.invariato ? 'text-(--fg3)' : 'font-bold text-(--warn-fg)'">
                {{ rigaObiettivo.invariato ? 'invariato' : 'Cambiato' }}
              </td>
            </tr>
            <template v-for="s in gruppi" :key="s.titolo ?? 'peso'">
              <tr v-if="s.titolo"><td colspan="4" class="border-t border-(--div) bg-(--soft) px-5 pt-3.5 pb-2 text-sm font-bold text-(--fg)">{{ s.titolo }}</td></tr>
              <tr v-for="r in s.visibili" :key="r.label" class="border-t" data-test="confronto-riga">
                <td class="px-5 py-2.5 font-semibold text-(--fg2)">{{ r.label }}</td>
                <td class="px-3 py-2.5 text-right tabular-nums">{{ formattaCella(r.a, r.unita, r.decimali) }}</td>
                <td class="px-3 py-2.5 text-right tabular-nums">{{ formattaCella(r.b, r.unita, r.decimali) }}</td>
                <!-- Un colore solo (deciso da Andrea il 2026-12-23): se un calo o un aumento sia un bene lo giudica il professionista. -->
                <!-- Senza spazio sopra e sotto: la linea dello zero prosegue da una riga all'altra. -->
                <td class="h-px px-5 py-0 text-right" :class="r.variazione ? 'font-bold text-(--fg)' : 'text-(--fg3)'">
                  <div class="flex h-full items-center gap-4 max-sm:flex-col max-sm:items-stretch max-sm:justify-center max-sm:gap-1 max-sm:py-2">
                    <div :class="!r.relativa && 'max-sm:hidden'" class="relative h-1.5 flex-none sm:h-full sm:min-h-10 sm:flex-1 max-sm:order-last" aria-hidden="true">
                      <span class="absolute inset-y-0 left-1/2 w-px -translate-x-1/2 bg-(--bd2)" />
                      <!-- :style solo per lato e lunghezza, che dipendono dai dati. -->
                      <span
                        v-if="r.relativa"
                        class="absolute top-1/2 h-1.5 min-w-0.5 bg-(--fg4) -translate-y-1/2 sm:h-2.5"
                        :class="r.relativa < 0 ? 'rounded-l-full' : 'rounded-r-full'"
                        :style="stileBarra(r.relativa)"
                        data-test="confronto-barra"
                      />
                    </div>
                    <span class="whitespace-nowrap tabular-nums sm:w-20">{{ formattaVariazione(r.variazione, r.unita, r.decimali) }}</span>
                  </div>
                </td>
              </tr>
              <tr v-if="!mostraTutto && s.raccolte.length" class="border-t">
                <td colspan="4" class="space-y-2 px-5 py-3 text-[13px] max-sm:text-xs">
                  <div v-for="x in s.raccolte" :key="x.chiave" class="flex items-baseline gap-x-5 gap-y-1 max-sm:flex-col" :data-test="`confronto-${x.chiave}`">
                    <span class="shrink-0 text-(--fg3)">{{ x.titolo }}</span>
                    <ul class="flex flex-wrap gap-x-5 gap-y-1">
                      <li v-for="v in x.voci" :key="v.nome" class="text-(--fg2)">{{ v.nome }} <span class="font-semibold whitespace-nowrap tabular-nums text-(--fg)">{{ v.valore }}</span></li>
                    </ul>
                  </div>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>
    </div>
    <p v-if="cambiati" class="text-xs text-(--fg3)" data-test="confronto-nota">Le barre mostrano di quanto è cambiato ogni valore, in %.</p>
  </div>
</template>
