<script setup lang="ts">
import { computed } from 'vue'
import type { Appuntamento } from '@/api/agenda'
import { impaginaSovrapposizioni, minutiDaOra, oraDaMinuti, ORA_FINE_MIN, ORA_ORIGINE_MIN } from '@/utils/agenda'
import { aspettoEvento, daConcludere, etichettaEvento, iconaTipo, titolo, type Momento } from '@/utils/agendaStile'
import { eventiDelGiorno } from '@/utils/blocchi'

// La giornata in una riga, dentro la fascia della Dashboard: ogni impegno al suo orario, più l'ora corrente.
// Non compare se oggi non c'è nulla con un orario. Annullate e promemoria senza orario restano fuori.
const props = defineProps<{
  /** Impegni della settimana: servono tutti, perché un'indisponibilità può essere iniziata prima di oggi. */
  appuntamenti: Appuntamento[]
  momento: Momento
}>()

const GIORNO_MIN = 24 * 60
/** Larghezza con cui si disegna un promemoria, che non ha durata. */
const DURATA_SENZA_FINE = 30
/** Altezza di una corsia e del bordo sopra e sotto, in px. */
const CORSIA_PX = 22
const BORDO_PX = 5

const impegni = computed(() =>
  eventiDelGiorno(props.appuntamenti, props.momento.oggi).flatMap((a) => {
    if (a.oraInizio === null || a.stato === 'ANNULLATA') return []
    const inizioMin = minutiDaOra(a.oraInizio)
    const fineMin = Math.min(Math.max(inizioMin + (a.durataMinuti ?? DURATA_SENZA_FINE), inizioMin + 15), GIORNO_MIN)
    return [{ a, inizioMin, fineMin }]
  }),
)

/** 07:00–20:00 come l'agenda, allargate all'ora intera se un impegno sta fuori. */
const intervallo = computed(() => ({
  da: Math.min(ORA_ORIGINE_MIN, ...impegni.value.map((i) => Math.floor(i.inizioMin / 60) * 60)),
  a: Math.max(ORA_FINE_MIN, ...impegni.value.map((i) => Math.ceil(i.fineMin / 60) * 60)),
}))

function percento(minuti: number): number {
  return ((minuti - intervallo.value.da) * 100) / (intervallo.value.a - intervallo.value.da)
}

const ore = computed(() => {
  const { da, a } = intervallo.value
  return Array.from({ length: (a - da) / 60 - 1 }, (_, i) => da / 60 + i + 1).map((ora) => ({ ora, left: `${percento(ora * 60)}%` }))
})

/** Le indisponibilità fanno da sfondo, a tutta altezza; gli altri impegni sovrapposti si dividono le corsie. */
const suCorsie = computed(() => impaginaSovrapposizioni(impegni.value.filter((i) => i.a.tipo !== 'BLOCCO')))
const altezzaPx = computed(() => Math.max(2, ...suCorsie.value.map((i) => i.corsie)) * CORSIA_PX + BORDO_PX * 2)

const riquadri = computed(() => {
  const interno = altezzaPx.value - BORDO_PX * 2
  const sfondo = impegni.value.filter((i) => i.a.tipo === 'BLOCCO').map((i) => ({ ...i, corsia: 0, corsie: 1 }))
  return [...sfondo, ...suCorsie.value].map(({ a, inizioMin, fineMin, corsia, corsie }) => {
    const nome = titolo(a)
    const persona = a.tipo !== 'BLOCCO' && a.tipo !== 'PROMEMORIA' && !!(a.pazienteNome || a.pazienteCognome)
    return {
      a,
      iniziali: persona ? `${a.pazienteNome?.[0] ?? ''}${a.pazienteCognome?.[0] ?? ''}` : null,
      // La visita in studio e il videoconsulto si distinguono nell'elenco sotto: qui l'icona ruberebbe posto al nome.
      icona: persona ? null : iconaTipo(a),
      // Nome e cognome su due righe quando il riquadro è alto; in una corsia bassa serve più larghezza.
      righe: persona && corsie === 1 ? [a.pazienteNome, a.pazienteCognome].filter(Boolean) : [nome],
      basso: corsie > 1,
      etichetta: etichettaEvento(a, props.momento),
      classi: classi(a),
      stile: {
        left: `${percento(inizioMin)}%`,
        width: `${percento(fineMin) - percento(inizioMin)}%`,
        top: `${BORDO_PX + (corsia * interno) / corsie}px`,
        height: `${interno / corsie - (corsie > 1 ? 1 : 0)}px`,
      },
    }
  })
})

function classi(a: Appuntamento): string {
  if (a.tipo === 'BLOCCO') return 'bg-(--hero-track) text-(--on-hero-2)'
  // Contorno e non icona: nel riquadro di una visita breve l'icona ruberebbe posto al nome.
  if (daConcludere(a, props.momento)) return 'bg-(--giornata-fatta) text-(--giornata-fatta-fg) border border-(--on-hero-warn)'
  if (aspettoEvento(a, props.momento) === 'passato') return 'bg-(--giornata-fatta) text-(--giornata-fatta-fg)'
  return a.tipo === 'PROMEMORIA' ? 'bg-(--giornata-promemoria) text-(--giornata-promemoria-fg)' : 'bg-(--giornata-visita) text-(--giornata-visita-fg)'
}

const adesso = computed(() => {
  const { minuti } = props.momento
  if (minuti < intervallo.value.da || minuti > intervallo.value.a) return null
  return { ora: oraDaMinuti(minuti), left: `${percento(minuti)}%` }
})
</script>

<template>
  <div v-if="riquadri.length" class="@container pt-9" data-test="dashboard-giornata">
    <div class="relative rounded-lg bg-(--hero-track)" :style="{ height: `${altezzaPx}px` }">
      <span v-for="o in ore" :key="o.ora" class="absolute inset-y-0 w-px bg-(--on-hero)/25" :style="{ left: o.left }" aria-hidden="true" />

      <!-- Prima degli impegni, quindi dietro: non attraversa i nomi. -->
      <div v-if="adesso" class="pointer-events-none absolute -top-1.5 bottom-0 -ml-px w-0.5 bg-(--lime)" :style="{ left: adesso.left }" aria-hidden="true" data-test="giornata-adesso">
        <span class="absolute bottom-full left-1/2 -translate-x-1/2 rounded bg-(--lime) px-1.5 text-xs leading-4.5 font-semibold text-(--on-lime) tabular-nums">{{ adesso.ora }}</span>
      </div>

      <ul aria-label="Impegni di oggi">
        <li v-for="r in riquadri" :key="r.a.id" class="@container absolute" :style="r.stile">
          <router-link
            :to="{ path: '/agenda', query: { evento: r.a.id, data: r.a.data } }"
            :aria-label="r.etichetta"
            :title="r.etichetta"
            class="flex size-full items-center justify-center overflow-hidden rounded-md text-xs leading-tight font-semibold transition-[filter] outline-none hover:brightness-95 focus-visible:ring-2 focus-visible:ring-(--lime) dark:hover:brightness-110"
            :class="[r.classi, r.basso ? '@min-[5.25rem]:justify-start @min-[5.25rem]:px-1.5' : '@min-[3.75rem]:justify-start @min-[3.75rem]:px-1']"
          >
            <component :is="r.icona" v-if="r.icona" :size="12" class="hidden shrink-0 @min-[1rem]:block" :class="r.basso ? '@min-[5.25rem]:mr-1' : '@min-[3.75rem]:mr-1'" aria-hidden="true" />
            <span v-if="r.iniziali" class="hidden @min-[1.5rem]:block" :class="r.basso ? '@min-[5.25rem]:hidden' : '@min-[3.75rem]:hidden'" aria-hidden="true">{{ r.iniziali }}</span>
            <span class="hidden min-w-0" :class="r.basso ? '@min-[5.25rem]:block' : '@min-[3.75rem]:block'">
              <span v-for="riga in r.righe" :key="riga!" class="block truncate">{{ riga }}</span>
            </span>
          </router-link>
        </li>
      </ul>
    </div>

    <!-- Tutte le ore quando c'è posto, altrimenti una ogni tre. -->
    <div class="relative mt-1.5 h-4 text-xs leading-4 text-(--on-hero-2) tabular-nums" aria-hidden="true">
      <span v-for="o in ore" :key="o.ora" class="absolute -translate-x-1/2" :class="o.ora % 3 ? 'hidden @min-[36rem]:block' : ''" :style="{ left: o.left }">{{ o.ora }}</span>
    </div>
  </div>
</template>
