<script setup lang="ts">
import { computed } from 'vue'
import { Lock } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { giorniDellaSettimana } from '@/utils/agenda'
import { eVisitaAttiva } from '@/utils/agendaStile'
import { coperturaIntera, eventiDelGiorno } from '@/utils/blocchi'
import { festivitaDelGiorno } from '@/utils/festivita'

// Colpo d'occhio sulla settimana corrente: visite e promemoria da fare.
// Ogni giorno apre l'Agenda nella vista Giorno su quella data (`?data=…&vista=giorno`).
const props = defineProps<{
  oggi: string
  /** Appuntamenti nella finestra del riepilogo; `null` finché i dati non sono disponibili. */
  appuntamenti: Appuntamento[] | null
  errore: boolean
}>()

const GIORNI_BREVI = ['dom', 'lun', 'mar', 'mer', 'gio', 'ven', 'sab']

const giorni = computed(() =>
  giorniDellaSettimana(props.oggi).map((iso, indice) => {
    const eventi = props.appuntamenti ? eventiDelGiorno(props.appuntamenti, iso) : []
    const bloccoIntero = eventi.find((a) => a.tipo === 'BLOCCO' && coperturaIntera(a, iso))
    const visite = eventi.filter(eVisitaAttiva)
    const video = visite.filter((a) => a.tipo === 'VIDEOCONSULTO').length
    const promemoria = eventi.filter((a) => a.tipo === 'PROMEMORIA' && !a.fatto).length
    const giornoSettimana = (indice + 1) % 7
    const oggi = iso === props.oggi
    return {
      iso,
      oggi,
      etichetta: oggi ? 'oggi' : GIORNI_BREVI[giornoSettimana],
      numero: Number(iso.slice(8, 10)),
      visite: visite.length,
      studio: visite.length - video,
      video,
      promemoria,
      blocco: bloccoIntero ? bloccoIntero.testo || 'Indisponibilità' : null,
      festa: festivitaDelGiorno(iso),
      weekend: giornoSettimana === 0 || giornoSettimana === 6,
    }
  }),
)

function descrizione(g: (typeof giorni.value)[number]): string {
  const giorno = `${g.oggi ? 'Oggi' : g.etichetta} ${g.numero}${g.festa ? `, ${g.festa}` : ''}`
  if (props.appuntamenti === null) return giorno
  const visite = g.visite === 0 ? 'nessuna visita' : g.visite === 1 ? '1 visita' : `${g.visite} visite`
  const promemoria = g.promemoria > 0 ? `, ${g.promemoria} promemoria da fare` : ''
  const blocco = !g.blocco ? '' : g.blocco === 'Indisponibilità' ? ', indisponibilità' : `, indisponibilità: ${g.blocco}`
  return `${giorno}: ${visite}${promemoria}${blocco}`
}
</script>

<template>
  <nav
    aria-label="Impegni della settimana corrente, da lunedì a domenica"
    class="grid grid-cols-7 overflow-clip rounded-2xl border border-(--bd) bg-(--surf)"
    data-test="dashboard-settimana"
  >
    <router-link
      v-for="g in giorni"
      :key="g.iso"
      :to="{ name: 'agenda', query: { data: g.iso, vista: 'giorno' } }"
      :aria-label="descrizione(g)"
      :title="g.festa ?? undefined"
      class="group flex min-w-0 flex-col items-center gap-1 border-l border-(--div) px-1 py-3 transition-colors first:border-l-0 sm:items-start sm:px-4"
      :class="g.oggi ? 'bg-(--mint)' : g.weekend || g.blocco ? 'bg-(--agenda-domenica) hover:brightness-95 dark:hover:brightness-110' : 'hover:bg-(--soft)'"
      :data-test="`dashboard-giorno-${g.iso}`"
    >
      <span
        class="text-xs"
        :class="g.oggi ? 'font-semibold text-(--green-d)' : g.festa ? 'text-(--warn-fg)' : 'text-(--fg3)'"
      >{{ g.etichetta }}</span>
      <span
        class="font-heading text-2xl leading-none tabular-nums"
        :class="g.oggi ? (g.festa ? 'text-(--warn-fg)' : 'text-(--green-d)') : g.weekend || g.festa ? 'text-(--fg3)' : 'text-(--fg)'"
      >{{ g.numero }}</span>
      <span v-if="appuntamenti !== null" class="mt-1 flex min-h-2 flex-wrap items-center justify-center gap-0.5 sm:justify-start sm:gap-1" aria-hidden="true">
        <template v-if="g.visite || g.promemoria">
          <!-- Un pallino per tipo, qualunque sia il numero: i conteggi stanno nel testo sotto e nell'aria-label. -->
          <span v-if="g.studio" class="size-1.5 rounded-full bg-(--green)" />
          <span v-if="g.video" class="size-1.5 rounded-full bg-(--ev-video-fg)" />
          <span v-if="g.promemoria" class="size-1.5 rounded-full bg-(--warn-fg)" />
        </template>
        <span v-else-if="!g.blocco" class="h-px w-3 bg-(--bd2)" />
        <!-- Giorno con indisponibilità: lucchetto come nell'agenda, su fondo appena più scuro. -->
        <Lock v-if="g.blocco" :size="10" class="text-(--fg3)" data-test="lucchetto" />
      </span>
      <span v-if="appuntamenti !== null" class="hidden min-w-0 max-w-full text-[11px] text-(--fg3) sm:flex sm:flex-wrap sm:gap-x-1.5">
        <span v-if="g.visite">{{ g.visite === 1 ? '1 visita' : `${g.visite} visite` }}</span>
        <span v-if="g.promemoria">{{ g.promemoria }} promemoria</span>
        <span v-if="g.festa" class="min-w-0 max-w-full truncate text-(--warn-fg)">{{ g.festa }}</span>
        <span v-if="g.blocco" class="min-w-0 max-w-full truncate" :title="g.blocco">{{ g.blocco }}</span>
        <span v-else-if="!g.festa && !g.visite && !g.promemoria">Libero</span>
      </span>
    </router-link>
    <p v-if="appuntamenti === null" class="col-span-full border-t border-(--div) px-3 py-2 text-xs text-(--fg3)" role="status">
      {{ errore ? 'Riepilogo agenda non disponibile.' : 'Caricamento del riepilogo agenda…' }}
    </p>
  </nav>
</template>
