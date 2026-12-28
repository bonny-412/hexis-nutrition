<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { CalendarPlus, Check, CircleAlert } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import BloccoImpegni from '@/components/agenda/BloccoImpegni.vue'
import OrarioVuoto from '@/components/agenda/OrarioVuoto.vue'
import type { Appuntamento } from '@/api/agenda'
import { useMomento } from '@/composables/useAdesso'
import { giornoPerEsteso } from '@/utils/data'
import { festivitaDelGiorno } from '@/utils/festivita'
import { coperturaIntera, eventiDelGiorno } from '@/utils/blocchi'
import { copre, fasceDellaSettimana } from '@/utils/fasceAgenda'
import {
  giorniDellaSettimana,
  gruppiConNomiCoperti,
  impaginaSovrapposizioni,
  lineaAdesso,
  posizioneEvento,
  oraDaMinuti,
  ritagliaInGriglia,
  scorrimentoIniziale,
  stileCorsia,
  oraCoperta,
} from '@/utils/agenda'
import { oraFine, orarioBlocco, titolo, veste } from '@/utils/agendaStile'

const props = defineProps<{
  riferimento: string
  appuntamenti: Appuntamento[]
  /** Filtro attivo: "libera" sarebbe falso, gli impegni ci sono ma sono nascosti. */
  filtroAttivo?: boolean
}>()
const emit = defineEmits<{
  dettaglio: [appuntamento: Appuntamento]
  /** Clic su un blocco di impegni sovrapposti: il popup li scorre. */
  dettaglioGruppo: [appuntamenti: Appuntamento[]]
  nuovo: [data: string, ora?: string]
  apriGiorno: [iso: string]
}>()

const NOMI_GIORNI = ['lun', 'mar', 'mer', 'gio', 'ven', 'sab', 'dom']
const ORE = Array.from({ length: 13 }, (_, i) => 7 + i)
/** Righe della fascia in alto, compresa quella di «altri N». */
const MAX_RIGHE = 3
/** Colonna delle ore e sette giorni, mai sotto i 120 px: sul telefono si scorre di lato. */
const COLONNE = 'grid grid-cols-[56px_repeat(7,minmax(118px,1fr))]'

const momento = useMomento()

const giorni = computed(() => giorniDellaSettimana(props.riferimento))
const fasce = computed(() => fasceDellaSettimana(props.appuntamenti, giorni.value))

/** Oltre le tre righe l'ultima diventa «altri N»: le fasce che non ci stanno si contano su ogni giorno che coprono. */
const fasciaInAlto = computed(() => {
  const pieni = giorni.value.map((_, i) => fasce.value.some((f) => f.riga >= MAX_RIGHE && copre(f, i)))
  const nascosta = (f: (typeof fasce.value)[number]) =>
    f.riga >= MAX_RIGHE || (f.riga === MAX_RIGHE - 1 && pieni.some((pieno, i) => pieno && copre(f, i)))
  const visibili = fasce.value.filter((f) => !nascosta(f)).map((f) => ({ ...f, ...veste(f.a, momento.value) }))
  const altri = giorni.value
    .map((iso, i) => ({ iso, indice: i, quanti: fasce.value.filter((f) => nascosta(f) && copre(f, i)).length }))
    .filter((g) => g.quanti > 0)
  const righe = altri.length > 0 ? MAX_RIGHE : Math.max(0, ...visibili.map((f) => f.riga + 1))
  return { visibili, altri, righe }
})

/** Ciò che dura più giorni dice già «dal … al …»; agli altri si aggiunge il giorno, che si vede solo dalla colonna. */
function etichettaFascia({ a, etichetta }: { a: Appuntamento; etichetta: string }): string {
  return a.dataFine && a.dataFine !== a.data ? etichetta : `${giornoPerEsteso(a.data)}, ${etichetta}`
}

const colonne = computed(() =>
  giorni.value.map((iso, i) => {
    // Ciò che copre l'intera giornata sta nella fascia in alto, non in griglia.
    const inGriglia = eventiDelGiorno(
      props.appuntamenti.filter((a) => !(a.tipo === 'BLOCCO' && coperturaIntera(a, iso))),
      iso,
    )
      .filter((a) => a.oraInizio !== null)
      .map((a) => ({ a, ...ritagliaInGriglia(a.oraInizio as string, a.durataMinuti) }))
    // Se sfalsati si coprirebbero i nomi, gli impegni diventano un blocco solo. Le indisponibilità restano fuori:
    // possono durare ore e il blocco nasconderebbe mezza giornata.
    const gruppi = gruppiConNomiCoperti(inGriglia.filter((e) => e.a.tipo !== 'BLOCCO'), (e) => e.a.stato !== 'ANNULLATA')
    const raggruppati = new Set(gruppi.flat())
    const blocchi = gruppi.map((g) => {
      const inizioMin = Math.min(...g.map((e) => e.inizioMin))
      const fineMin = Math.max(...g.map((e) => e.fineMin))
      return { a: g[0]!.a, gruppo: g.map((e) => e.a), inizioMin, fineMin, ...posizioneEvento(oraDaMinuti(inizioMin), fineMin - inizioMin) }
    })
    const daDisegnare = [...inGriglia.filter((e) => !raggruppati.has(e)).map((e) => ({ ...e, gruppo: null })), ...blocchi]
    const chiuso = fasce.value.some((f) => f.a.tipo === 'BLOCCO' && copre(f, i))
    return {
      iso,
      nome: NOMI_GIORNI[i],
      numero: Number(iso.slice(8)),
      festa: festivitaDelGiorno(iso),
      eOggi: iso === momento.value.oggi,
      passato: iso < momento.value.oggi,
      scuro: i >= 5 || chiuso,
      eventi: impaginaSovrapposizioni<(typeof daDisegnare)[number]>(daDisegnare).map((e) => ({
        ...e,
        ...veste(e.a, momento.value),
        // Sotto i 30 minuti di altezza c'è posto per una riga sola.
        unaRiga: e.fineMin - e.inizioMin < 30,
        orario: e.a.tipo === 'BLOCCO' ? orarioBlocco(e.a) : [e.a.oraInizio, oraFine(e.a)].filter(Boolean).join('–'),
      })),
    }
  }),
)

/** Come un impegno, ma 4 px più stretto: a destra spunta il bordo del «foglio» sotto. */
function stileBlocco(e: { topPx: number; altezzaPx: number; corsia: number; corsie: number }) {
  const { left, width, zIndex } = stileCorsia(e.corsia, e.corsie)
  return { top: `${e.topPx}px`, height: `${e.altezzaPx}px`, left, width: `calc(${width} - 4px)`, zIndex }
}

/** Settimana senza nessun impegno: un solo messaggio in alto invece di una scritta per colonna. */
const settimanaVuota = computed(() => giorni.value.every((iso) => eventiDelGiorno(props.appuntamenti, iso).length === 0))
/** I festivi si dicono nel messaggio: "libera" da sola farebbe pensare a sette giorni lavorativi. */
const festiviSettimana = computed(() => colonne.value.filter((c) => c.festa).length)
/** "Nuovo appuntamento" propone oggi se la settimana lo contiene, altrimenti il primo giorno non festivo. */
const dataNuovo = computed(() => (colonne.value.find((c) => c.eOggi) ?? colonne.value.find((c) => !c.festa) ?? colonne.value[0]).iso)

const adesso = computed(() => {
  const { oggi, minuti } = momento.value
  return giorni.value.includes(oggi) ? lineaAdesso(minuti) : null
})

// Posizione iniziale: un'ora prima di adesso nella settimana di oggi (e, se si scorre di lato, da oggi),
// altrimenti le 08:00. Solo al montaggio e al cambio di settimana: dopo un salvataggio non si riscorre.
const scorrimento = ref<HTMLElement | null>(null)
function posiziona() {
  const el = scorrimento.value
  if (!el) return
  const indiceOggi = giorni.value.indexOf(momento.value.oggi)
  el.scrollTop = scorrimentoIniziale(indiceOggi === -1 ? null : momento.value.minuti)
  el.scrollLeft = (Math.max(indiceOggi, 0) * Math.max(el.scrollWidth - 56, 0)) / 7
}
onMounted(posiziona)
watch(() => giorni.value[0], posiziona, { flush: 'post' })
</script>

<template>
  <!-- Alta quanto resta nella finestra sotto intestazione e barra (10rem; 13rem sul telefono, con la barra su due righe).
       Bordo e raggio sono del riquadro che la contiene. -->
  <section
    class="flex h-[calc(100dvh-13rem)] min-h-[480px] flex-col bg-(--surf) sm:h-[calc(100dvh-10rem)]"
    data-test="agenda-settimana"
  >
    <div
      v-if="settimanaVuota"
      class="flex flex-none flex-wrap items-center justify-between gap-3 border-b border-(--bd) bg-(--soft) px-5 py-3"
      data-test="settimana-vuota"
    >
      <p v-if="filtroAttivo" class="text-sm text-(--fg3)">Nessun impegno di questo tipo in questi sette giorni.</p>
      <template v-else>
        <p class="text-sm text-(--fg3)">
          <span class="font-heading text-base text-(--fg)">Settimana libera.</span> Nessun impegno in questi sette giorni<template v-if="festiviSettimana === 1">, uno è festivo</template><template v-else-if="festiviSettimana > 1">, {{ festiviSettimana }} sono festivi</template>.
        </p>
        <Button size="sm" @click="emit('nuovo', dataNuovo)"><CalendarPlus :size="14" /> Nuovo appuntamento</Button>
      </template>
    </div>

    <div ref="scorrimento" class="min-h-0 flex-1 overflow-auto" data-test="settimana-scorrimento">
      <div class="min-w-[882px]">
        <!-- Intestazione dei giorni e fascia in alto: restano ferme mentre la griglia scorre. -->
        <div class="sticky top-0 z-30 border-b border-(--bd) bg-(--surf)">
          <div :class="COLONNE">
            <div class="sticky left-0 z-10 bg-(--surf)" />
            <div
              v-for="c in colonne"
              :key="c.iso"
              class="flex min-w-0 items-center gap-1.5 border-l border-(--bd) px-2 py-2"
              :class="c.scuro ? 'bg-(--agenda-domenica)' : ''"
              :data-test="`settimana-intestazione-${c.iso}`"
            >
              <span class="text-xs font-semibold" :class="c.eOggi ? 'text-(--green-d)' : 'text-(--fg3)'">{{ c.nome }}</span>
              <span
                class="flex size-7 flex-none items-center justify-center rounded-full font-heading text-base"
                :class="c.eOggi ? 'bg-(--green) text-(--on-green)' : c.passato ? 'text-(--fg3)' : 'text-(--fg)'"
                :aria-current="c.eOggi ? 'date' : undefined"
              >
                {{ c.numero }}
              </span>
              <span v-if="c.festa" class="min-w-0 truncate text-xs font-semibold text-(--warn-fg)" :title="c.festa">{{ c.festa }}</span>
            </div>
          </div>

          <!-- :style solo per gridColumn e gridRow: la posizione di una fascia e il numero di righe dipendono dai dati. -->
          <div v-if="fasciaInAlto.visibili.length > 0" :class="COLONNE" class="auto-rows-[24px] gap-y-0.5 pb-1" data-test="settimana-fascia">
            <!-- Occupa la colonna delle ore su tutte le righe: scorrendo di lato le fasce le passano sotto. -->
            <div class="sticky left-0 z-10 col-start-1 bg-(--surf)" :style="{ gridRow: `1 / span ${fasciaInAlto.righe}` }" data-test="settimana-fascia-ore" />
            <button
              v-for="f in fasciaInAlto.visibili"
              :key="f.a.id"
              type="button"
              class="flex min-w-0 scroll-ml-14 items-center gap-1 rounded-[6px] px-1.5 text-left text-xs font-semibold focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--ring)"
              :class="[f.classi, f.continuaPrima ? 'rounded-l-none' : 'ml-0.5', f.continuaDopo ? 'rounded-r-none' : 'mr-0.5']"
              :style="{ gridColumn: `${f.daIndice + 2} / ${f.aIndice + 3}`, gridRow: f.riga + 1 }"
              :title="f.etichetta"
              :aria-label="etichettaFascia(f)"
              :data-test="`agenda-evento-${f.a.id}`"
              @click="emit('dettaglio', f.a)"
            >
              <Check v-if="f.spunta" :size="12" class="flex-none" aria-hidden="true" />
              <component :is="f.icona" v-if="f.icona" :size="12" class="flex-none" aria-hidden="true" />
              <span class="truncate">{{ titolo(f.a) }}</span>
            </button>
            <Button
              v-for="g in fasciaInAlto.altri"
              :key="g.iso"
              type="button"
              variant="ghost"
              size="xs"
              class="mx-0.5 h-6 justify-start"
              :style="{ gridColumn: g.indice + 2, gridRow: MAX_RIGHE }"
              :data-test="`settimana-altri-${g.iso}`"
              @click="emit('apriGiorno', g.iso)"
            >
              altri {{ g.quanti }}
            </Button>
          </div>
        </div>

        <!-- Griglia oraria -->
        <div :class="COLONNE">
          <div class="sticky left-0 z-20 bg-(--surf)">
            <div v-for="h in ORE" :key="h" class="h-16 pr-2 pt-0.5 text-right text-xs font-semibold text-(--fg3)" :class="{ invisible: oraCoperta(h, adesso) }">
              {{ String(h).padStart(2, '0') }}:00
            </div>
            <div
              v-if="adesso"
              class="absolute right-1 -translate-y-1/2 rounded bg-(--danger) px-1 text-xs font-bold text-(--on-danger)"
              :style="{ top: `${adesso.top}px` }"
              data-test="settimana-ora-adesso"
            >
              {{ adesso.ora }}
            </div>
          </div>
          <div
            v-for="c in colonne"
            :key="c.iso"
            class="relative isolate min-w-0 border-l border-(--bd)"
            :class="c.scuro ? 'bg-(--agenda-domenica)' : ''"
            :data-test="`settimana-colonna-${c.iso}`"
          >
            <div v-for="h in ORE" :key="h" class="h-16 border-t border-(--div)" />
            <OrarioVuoto @scegli="(ora) => emit('nuovo', c.iso, ora)" />

            <!-- :style solo per top/height/left/width: valori dinamici da posizioneEvento e dalle corsie (eccezione approvata); vale anche per la linea dell'ora corrente. -->
            <template v-for="e in c.eventi" :key="e.a.id">
              <BloccoImpegni
                v-if="e.gruppo"
                :eventi="e.gruppo"
                :inizio-min="e.inizioMin"
                :fine-min="e.fineMin"
                :altezza-px="e.altezzaPx"
                :giorno="giornoPerEsteso(c.iso)"
                :style="stileBlocco(e)"
                :data-test="`agenda-blocco-${e.a.id}`"
                @click="emit('dettaglioGruppo', e.gruppo)"
              />
              <button
                v-else
                type="button"
                class="absolute flex scroll-ml-14 scroll-mt-32 flex-col overflow-hidden rounded-[6px] px-1.5 text-left text-xs ring-1 ring-(--surf) focus-visible:z-20! focus-visible:outline-2 focus-visible:outline-(--ring)"
                :class="e.classi"
                :style="{ top: `${e.topPx}px`, height: `${e.altezzaPx}px`, ...stileCorsia(e.corsia, e.corsie) }"
                :title="e.etichetta"
                :aria-label="`${giornoPerEsteso(c.iso)}, ${e.etichetta}`"
                :data-test="`agenda-evento-${e.a.id}`"
                @click="emit('dettaglio', e.a)"
              >
                <span class="flex w-full items-center gap-1 font-bold leading-4">
                  <Check v-if="e.spunta" :size="12" class="flex-none" aria-hidden="true" />
                  <CircleAlert v-if="e.sospeso" :size="12" class="flex-none text-(--warn-fg)" aria-hidden="true" data-test="segno-da-concludere" />
                  <component :is="e.icona" v-if="e.icona" :size="12" class="flex-none" aria-hidden="true" />
                  <span class="truncate">{{ e.unaRiga ? `${e.a.oraInizio} ${titolo(e.a)}` : titolo(e.a) }}</span>
                </span>
                <span v-if="!e.unaRiga" class="w-full truncate leading-4">{{ e.orario }}</span>
              </button>
            </template>

            <div
              v-if="c.eOggi && adesso"
              class="pointer-events-none absolute inset-x-0 z-10 h-0.5 bg-(--danger)"
              :style="{ top: `${adesso.top}px` }"
              data-test="settimana-linea-adesso"
            />
          </div>
        </div>
      </div>
    </div>
  </section>
</template>
