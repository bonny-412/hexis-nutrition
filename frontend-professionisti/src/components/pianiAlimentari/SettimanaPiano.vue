<script setup lang="ts">
import { computed } from 'vue'
import type { GiornoSettimana } from '@/api/pianiAlimentari'
import type { GiornoDelPiano } from '@/utils/settimanaPiano'

/**
 * I sette giorni del piano a confronto con l'obiettivo: una barra per giorno, alta quanto le kcal e divisa per
 * l'energia di proteine, carboidrati e grassi. La linea tratteggiata è l'obiettivo. Cliccando un giorno si apre.
 * Sul telefono sette barre stanno strette: lì si vede in grande solo il giorno aperto, e gli altri sono iniziali con un
 * trattino che dice quanto sono pieni.
 */
const props = defineProps<{ giorni: GiornoDelPiano[]; obiettivo: number }>()
const selezionato = defineModel<GiornoSettimana>({ required: true })

// Un po' d'aria sopra la barra più alta, così il numero più grande non tocca il nome del giorno.
const scala = computed(() => Math.max(props.obiettivo, ...props.giorni.map((g) => g.kcal), 1) * 1.08)

/** Differenza dall'obiettivo; null se manca uno dei due. Colore sempre neutro: più o meno non è un errore. */
function differenza(giorno: GiornoDelPiano): number | null {
  return props.obiettivo > 0 && giorno.kcal > 0 ? Math.round(giorno.kcal) - Math.round(props.obiettivo) : null
}
function testoDifferenza(d: number | null): string {
  if (d === null) return ''
  if (d === 0) return 'in linea'
  return `${d > 0 ? '+' : '−'}${Math.abs(d)}`
}
function descrizione(giorno: GiornoDelPiano): string {
  if (!(giorno.kcal > 0)) return `${giorno.etichetta}, vuoto`
  const d = differenza(giorno)
  const confronto = d === null ? '' : d === 0 ? ", in linea con l'obiettivo" : `, ${Math.abs(d)} in ${d > 0 ? 'più' : 'meno'} dell'obiettivo`
  return `${giorno.etichetta}, ${Math.round(giorno.kcal)} kcal${confronto}`
}

/** Parti della barra, dall'alto: l'energia dei macro (4, 4 e 9 kcal per grammo). Senza macro la barra è intera. */
function parti(giorno: GiornoDelPiano): { colore: string; peso: number }[] {
  const energia = [
    { colore: 'var(--chart-2)', peso: giorno.grassi * 9 },
    { colore: 'var(--chart-3)', peso: giorno.carboidrati * 4 },
    { colore: 'var(--chart-1)', peso: giorno.proteine * 4 },
  ].filter((p) => p.peso > 0)
  return energia.length ? energia : [{ colore: 'var(--sage)', peso: 1 }]
}

const aperto = computed(() => props.giorni.find((g) => g.chiave === selezionato.value)!)
const nutrientiAperto = computed(() => [
  { etichetta: 'Proteine', grammi: aperto.value.proteine, colore: 'var(--chart-1)' },
  { etichetta: 'Carboidrati', grammi: aperto.value.carboidrati, colore: 'var(--chart-3)' },
  { etichetta: 'Grassi', grammi: aperto.value.grassi, colore: 'var(--chart-2)' },
])
/** Fondo scala della barra grande: dipende solo dal giorno aperto, così usa tutta la larghezza. */
const scalaAperto = computed(() => Math.max(props.obiettivo, aperto.value.kcal, 1) * 1.04)
/** Riempimento del trattino, in percentuale. Senza obiettivo il confronto è con il giorno più ricco. */
function riempimento(giorno: GiornoDelPiano): number {
  const riferimento = props.obiettivo > 0 ? props.obiettivo : Math.max(...props.giorni.map((g) => g.kcal), 1)
  return Math.min(100, (giorno.kcal / riferimento) * 100)
}
function oltre(giorno: GiornoDelPiano): boolean {
  return (differenza(giorno) ?? 0) > 0
}
</script>

<template>
  <div class="@container">
    <!-- Telefono -->
    <div class="flex flex-col p-3 sm:hidden">
      <div role="group" aria-label="Giorni della settimana" class="grid grid-cols-7 gap-1">
        <button
          v-for="giorno in giorni"
          :key="giorno.chiave"
          type="button"
          data-test="giorno-iniziale"
          :aria-pressed="selezionato === giorno.chiave"
          :aria-label="descrizione(giorno)"
          class="flex h-11 flex-col items-center justify-center gap-1 rounded-xl text-[15px] leading-5 transition-colors"
          :class="selezionato === giorno.chiave ? 'bg-(--mint) font-bold text-(--green-d)' : 'font-semibold text-(--fg2) hover:bg-(--soft)'"
          @click="selezionato = giorno.chiave"
        >
          {{ giorno.etichetta[0] }}
          <!-- Oltre l'obiettivo il trattino esce dal suo binario: un pezzetto in più a destra. -->
          <span class="relative h-1 w-5.5">
            <span class="block h-full overflow-hidden rounded-full bg-(--bd2)">
              <span class="block h-full rounded-full bg-(--fg3)" :style="{ width: `${riempimento(giorno)}%` }" />
            </span>
            <span v-if="oltre(giorno)" class="absolute top-0 left-[calc(100%+2px)] h-full w-1.5 rounded-full bg-(--fg)" />
          </span>
        </button>
      </div>

      <div class="mt-3 flex items-baseline justify-between gap-2">
        <h2 class="font-heading text-xl text-(--fg)" aria-live="polite">{{ aperto.etichetta }}</h2>
        <p class="whitespace-nowrap text-[13px] text-(--fg3)">
          <span class="mr-1 font-heading text-xl tabular-nums text-(--fg)">{{ Math.round(aperto.kcal) }}</span>
          {{ obiettivo > 0 ? `di ${Math.round(obiettivo)} kcal` : 'kcal' }}
        </p>
      </div>
      <div class="relative mt-2.5 h-6.5 rounded-lg bg-(--div)" aria-hidden="true">
        <div
          v-if="aperto.kcal > 0"
          data-test="barra-aperto"
          class="flex h-full gap-0.5 overflow-hidden rounded-lg transition-[width] duration-200 motion-reduce:transition-none"
          :style="{ width: `${(aperto.kcal / scalaAperto) * 100}%` }"
        >
          <span v-for="p in parti(aperto).reverse()" :key="p.colore" class="block min-w-0" :style="{ flex: `${p.peso} 1 0`, background: p.colore }" />
        </div>
        <span
          v-if="obiettivo > 0"
          class="absolute -top-1.5 -bottom-1.5 border-l-2 border-dashed border-(--fg)"
          :style="{ left: `${(obiettivo / scalaAperto) * 100}%` }"
        />
      </div>
      <dl class="mt-3.5 grid grid-cols-3 gap-3">
        <div v-for="n in nutrientiAperto" :key="n.etichetta">
          <dt class="flex items-center gap-1.5 text-[13px] text-(--fg2)">
            <span class="size-2.5 rounded-[3px]" :style="{ background: n.colore }" />{{ n.etichetta }}
          </dt>
          <dd class="font-heading text-lg tabular-nums text-(--fg)">
            {{ Math.round(n.grammi) }}<span class="ml-1 font-sans text-[13px] font-normal text-(--fg3)">g</span>
          </dd>
        </div>
      </dl>
    </div>

    <!-- Tablet e computer -->
    <div
      role="group" aria-label="Giorni della settimana"
      class="relative hidden grid-cols-7 gap-1 py-2 pr-3 pl-15 sm:grid"
    >
      <button
        v-for="giorno in giorni"
        :key="giorno.chiave"
        type="button"
        data-test="giorno-tab"
        :aria-pressed="selezionato === giorno.chiave"
        :aria-label="descrizione(giorno)"
        class="flex min-w-0 flex-col items-center rounded-xl pt-[7px] pb-2 transition-colors"
        :class="selezionato === giorno.chiave ? 'bg-(--mint)' : 'hover:bg-(--soft)'"
        @click="selezionato = giorno.chiave"
      >
        <span
          class="text-[13px] leading-5"
          :class="selezionato === giorno.chiave ? 'font-bold text-(--green-d)' : 'font-medium text-(--fg2)'"
        >
          <span class="@min-[52rem]:hidden">{{ giorno.etichetta.slice(0, 3) }}</span>
          <span class="hidden @min-[52rem]:inline">{{ giorno.etichetta }}</span>
        </span>
        <span class="relative flex h-22 w-full items-end justify-center border-b border-(--bd2)">
          <span
            v-if="giorno.kcal > 0"
            data-test="barra-giorno"
            class="flex w-[62%] max-w-[46px] flex-col gap-0.5 overflow-hidden rounded-t-[5px] transition-[height] duration-200 motion-reduce:transition-none"
            :style="{ height: `${(giorno.kcal / scala) * 100}%` }"
          >
            <span v-for="p in parti(giorno)" :key="p.colore" class="block min-h-0" :style="{ flex: `${p.peso} 1 0`, background: p.colore }" />
          </span>
          <span v-else class="pb-1.5 text-xs text-(--fg3)">vuoto</span>
        </span>
        <span class="mt-1 font-heading text-[15px] leading-5 tabular-nums text-(--fg)">
          {{ giorno.kcal > 0 ? Math.round(giorno.kcal) : '—' }}
        </span>
        <span
          class="min-h-4 text-xs leading-4 tabular-nums"
          :class="selezionato === giorno.chiave ? 'text-(--green-d)' : 'text-(--fg3)'"
        >{{ testoDifferenza(differenza(giorno)) }}</span>
      </button>

      <!-- 35px: margine e nome del giorno, sopra l'area delle barre. -->
      <div
        v-if="obiettivo > 0"
        aria-hidden="true" data-test="linea-obiettivo"
        class="pointer-events-none absolute right-3 left-15 border-t-2 border-dashed border-(--fg)/75 transition-[top] duration-200 motion-reduce:transition-none"
        :style="{ top: `calc(35px + 5.5rem * ${1 - obiettivo / scala})` }"
      >
        <span class="absolute right-[calc(100%+6px)] -top-4 text-right text-[11px] leading-[15px] text-(--fg2)">
          obiettivo
          <span class="block font-heading text-[13px] font-semibold tabular-nums text-(--fg)">{{ Math.round(obiettivo) }}</span>
        </span>
      </div>
    </div>
  </div>
</template>
