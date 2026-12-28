<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useElementSize } from '@vueuse/core'
import { CalendarPlus, CalendarX2, Check, CircleAlert, Play, Plus } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import OrarioVuoto from '@/components/agenda/OrarioVuoto.vue'
import DaFareOggi from '@/components/agenda/DaFareOggi.vue'
import AppuntamentoMenu, { type AzioneAppuntamento } from '@/components/agenda/AppuntamentoMenu.vue'
import type { Appuntamento } from '@/api/agenda'
import { useMomento } from '@/composables/useAdesso'
import { festivitaDelGiorno } from '@/utils/festivita'
import { coperturaIntera, eventiDelGiorno } from '@/utils/blocchi'
import { MINIMO_LIBERO_MIN, spaziLiberi } from '@/utils/spaziLiberi'
import {
  impaginaSovrapposizioni,
  lineaAdesso,
  minutiDaOra,
  ORA_FINE_MIN,
  ORA_ORIGINE_MIN,
  oraDaMinuti,
  posizioneEvento,
  raggruppaSovrapposti,
  ritagliaInGriglia,
  scorrimentoIniziale,
  stileAffiancato,
  oraCoperta,
} from '@/utils/agenda'
import { daConcludere, eVisitaAttiva, orarioBlocco, oraFine, sottotitolo, titolo, veste } from '@/utils/agendaStile'

const props = defineProps<{
  giorno: string
  appuntamenti: Appuntamento[]
  /** Tutti, anche i tipi nascosti dal filtro: «Avvia visita» si decide su questi. */
  tutti?: Appuntamento[]
  /** Filtro attivo: "libero" sarebbe falso, gli impegni ci sono ma sono nascosti. */
  filtroAttivo?: boolean
}>()
const emit = defineEmits<{
  azione: [appuntamento: Appuntamento, azione: AzioneAppuntamento]
  dettaglio: [appuntamento: Appuntamento]
  nuovo: [data: string, ora?: string]
}>()

const ORE = Array.from({ length: 13 }, (_, i) => 7 + i)
/** Sopra una fascia libera: l'annullato si riduce a una striscia, il promemoria tiene parte della colonna. */
const STRISCIA_PX = 48
/** Con una colonna larga la striscia ha posto per il nome. */
const STRISCIA_LARGA_PX = 180
const COLONNA_LARGA_PX = 560
/** Sotto questa larghezza dell'annullato si vede solo l'icona. */
const MINIMO_NOME_PX = 120
const PROMEMORIA_PCT = 50

const momento = useMomento()

const colonna = ref<HTMLElement | null>(null)
const { width: larghezzaColonna } = useElementSize(colonna)
const strisciaPx = computed(() => (larghezzaColonna.value >= COLONNA_LARGA_PX ? STRISCIA_LARGA_PX : STRISCIA_PX))

const festa = computed(() => festivitaDelGiorno(props.giorno))
const eOggi = computed(() => props.giorno === momento.value.oggi)
const delGiorno = computed(() => eventiDelGiorno(props.appuntamenti, props.giorno))
/** Senza impegni anche tra i tipi nascosti: il filtro non c'entra. */
const vuotoDavvero = computed(() => eventiDelGiorno(props.tutti ?? props.appuntamenti, props.giorno).length === 0)
const daFare = computed(() => delGiorno.value.filter((a) => a.tipo === 'PROMEMORIA' && a.oraInizio === null))

// Le indisponibilità che coprono tutta la giornata stanno in cima: la griglia resta cliccabile.
const intere = computed(() => props.appuntamenti.filter((a) => a.tipo === 'BLOCCO' && coperturaIntera(a, props.giorno)))
const fascia = computed(() => intere.value.map((a) => ({ a, ...veste(a, momento.value) })))
const scuro = computed(() => {
  const [anno, mese, giorno] = props.giorno.split('-').map(Number)
  return intere.value.length > 0 || new Date(anno, mese - 1, giorno).getDay() % 6 === 0
})

/** «Avvia visita» sta su un solo impegno: la visita di oggi in corso o, se non c'è, la prossima. */
const daAvviare = computed(() => {
  if (!eOggi.value) return null
  const prossime = eventiDelGiorno(props.tutti ?? props.appuntamenti, props.giorno)
    .filter((a) => a.oraInizio !== null && a.pazienteId !== null && a.stato === 'PROGRAMMATA' && eVisitaAttiva(a))
    .filter((a) => minutiDaOra(a.oraInizio!) + (a.durataMinuti ?? 0) > momento.value.minuti)
    .sort((a, b) => minutiDaOra(a.oraInizio!) - minutiDaOra(b.oraInizio!))
  return prossime[0]?.id ?? null
})

const liberi = computed(() => {
  if (props.filtroAttivo) return []
  return spaziLiberi(delGiorno.value, props.giorno, momento.value).flatMap((s) => {
    const inizioMin = Math.max(s.inizioMin, ORA_ORIGINE_MIN)
    const fineMin = Math.min(s.fineMin, ORA_FINE_MIN)
    // Dopo il ritaglio il buco può essere diventato troppo corto.
    if (fineMin - inizioMin < MINIMO_LIBERO_MIN) return []
    return [{
      inizioMin,
      fineMin,
      ora: oraDaMinuti(Math.max(s.propostaMin, ORA_ORIGINE_MIN)),
      testo: `Libero ${oraDaMinuti(inizioMin)}–${oraDaMinuti(fineMin)}`,
      ...posizioneEvento(oraDaMinuti(inizioMin), fineMin - inizioMin),
    }]
  })
})

type Intervallo = { inizioMin: number; fineMin: number }
const siToccano = (a: Intervallo, b: Intervallo) => a.inizioMin < b.fineMin && b.inizioMin < a.fineMin

/** Spazio tenuto a destra della colonna per chi si è fatto da parte: una quota più dei pixel. */
type Riserva = { pct: number; px: number }

/** Lo spazio che basta a tutti quelli dati. La quota di un promemoria contiene già la striscia, se non le sta accanto. */
function riserva(diLato: { riserva: Riserva }[]): Riserva {
  const pct = Math.max(0, ...diLato.map((e) => e.riserva.pct))
  return { pct, px: Math.max(0, ...diLato.filter((e) => e.riserva.pct === pct).map((e) => e.riserva.px)) }
}

/** `quota`% della colonna meno `px`, scritto nel modo più corto. */
function misura(quota: number, px: number): string {
  if (px === 0) return `${quota}%`
  return quota === 0 ? '0%' : `calc(${quota}% - ${px}px)`
}

/** Posizione orizzontale dentro ciò che resta della colonna, tolta la riserva. */
function restringi(stile: ReturnType<typeof stileAffiancato>, { pct, px }: Riserva) {
  if (pct === 0 && px === 0) return stile
  const togli = (valore: string) => {
    const quota = parseFloat(valore)
    return misura((quota * (100 - pct)) / 100, (quota * px) / 100)
  }
  return { ...stile, left: togli(stile.left), width: togli(stile.width) }
}

const impaginati = computed(() => {
  const inGriglia = delGiorno.value
    .filter((a) => a.oraInizio !== null && !intere.value.some((i) => i.id === a.id))
    .map((a) => ({ a, ...ritagliaInGriglia(a.oraInizio!, a.durataMinuti) }))
  // Annullati e promemoria non occupano: sopra una fascia «Libero» si fanno da parte, per non coprirla.
  const inBuco = (e: (typeof inGriglia)[number]) => liberi.value.some((l) => siToccano(e, l))
  const annullati = inGriglia.filter((e) => e.a.stato === 'ANNULLATA' && inBuco(e))
  const promemoria = inGriglia.filter((e) => e.a.tipo === 'PROMEMORIA' && inBuco(e))

  const largaPx = strisciaPx.value
  const strisce = impaginaSovrapposizioni(annullati).map((e) => ({
    ...e,
    striscia: largaPx / e.corsie < MINIMO_NOME_PX,
    lato: true,
    riserva: { pct: 0, px: largaPx },
    posizione: {
      left: `calc(100% - ${largaPx - (e.corsia * largaPx) / e.corsie}px)`,
      width: `${largaPx / e.corsie}px`,
      // Sopra chiunque stia nella stessa fascia oraria.
      zIndex: 5 + e.corsia,
    },
  }))
  const appunti = raggruppaSovrapposti(promemoria).flatMap((gruppo) => {
    // Accanto a una striscia il gruppo scala a sinistra di quanto è larga.
    const px = gruppo.some((e) => strisce.some((s) => siToccano(e, s))) ? largaPx : 0
    return impaginaSovrapposizioni(gruppo).map((e) => {
      const larghezza = PROMEMORIA_PCT / e.corsie
      return {
        ...e,
        striscia: false,
        lato: true,
        riserva: { pct: PROMEMORIA_PCT, px },
        posizione: { left: misura(100 - PROMEMORIA_PCT + e.corsia * larghezza, px), width: `${larghezza}%`, zIndex: 5 + e.corsia },
      }
    })
  })
  const diLato = [...strisce, ...appunti]

  // Lo spazio si toglie a tutto il gruppo sovrapposto: solo a chi tocca il lato, le corsie si accavallerebbero.
  const altri = raggruppaSovrapposti(inGriglia.filter((e) => !annullati.includes(e) && !promemoria.includes(e)))
    .flatMap((gruppo) => {
      const tolta = riserva(diLato.filter((l) => gruppo.some((e) => siToccano(e, l))))
      return impaginaSovrapposizioni(gruppo).map((e) => ({
        ...e,
        striscia: false,
        lato: false,
        riserva: { pct: 0, px: 0 },
        posizione: restringi(stileAffiancato(e.corsia, e.corsie), tolta),
      }))
    })
  return [...altri, ...diLato]
})

const eventi = computed(() =>
  impaginati.value.map((e) => {
    const orario = e.a.tipo === 'BLOCCO' ? orarioBlocco(e.a) : [e.a.oraInizio, oraFine(e.a)].filter(Boolean).join('–')
    const sospeso = daConcludere(e.a, momento.value) ? 'da concludere' : ''
    const aspetto = veste(e.a, momento.value)
    return {
      ...e,
      ...aspetto,
      // La striscia non ha posto per il testo: l'annullato, che non ha un'icona di tipo, prende quella dell'annullamento.
      icona: e.striscia ? CalendarX2 : aspetto.icona,
      // Sotto i 40 minuti di altezza c'è posto per una riga sola; sotto i 30 non ci sta il menu.
      unaRiga: e.fineMin - e.inizioMin < 40,
      basso: e.fineMin - e.inizioMin < 30,
      avvia: e.a.id === daAvviare.value,
      riga: [titolo(e.a), sospeso].filter(Boolean).join(' · '),
      sotto: [orario, sottotitolo(e.a), sospeso].filter(Boolean).join(' · '),
    }
  }),
)

/** La fascia libera si ferma prima di chi le sta sopra. */
const fasceLibere = computed(() =>
  liberi.value.map((l) => {
    const { pct, px } = riserva(impaginati.value.filter((e) => e.lato && siToccano(e, l)))
    const destra = pct === 0 ? (px === 0 ? null : `${px + 4}px`) : `calc(${pct}% + ${px + 4}px)`
    return { ...l, destra }
  }),
)

const adesso = computed(() => {
  const { minuti } = momento.value
  return eOggi.value ? lineaAdesso(minuti) : null
})

// Posizione iniziale: un'ora prima di adesso se il giorno è oggi, altrimenti le 08:00.
// Solo al montaggio e al cambio di giorno: dopo un salvataggio non si riscorre.
const scorrimento = ref<HTMLElement | null>(null)
function posiziona() {
  if (!scorrimento.value) return
  scorrimento.value.scrollTop = scorrimentoIniziale(eOggi.value ? momento.value.minuti : null)
}
onMounted(posiziona)
watch(() => props.giorno, posiziona, { flush: 'post' })
</script>

<template>
  <!-- Alta quanto resta nella finestra, come la Settimana. Bordo e raggio sono del riquadro che la contiene. -->
  <section
    class="flex h-[calc(100dvh-13rem)] min-h-[480px] flex-col bg-(--surf) sm:h-[calc(100dvh-10rem)]"
    data-test="agenda-giorno"
  >
    <h2 v-if="festa" class="flex-none border-b border-(--bd) px-4 py-2 text-sm font-semibold text-(--warn-fg)" data-test="agenda-festa">
      {{ festa }}
    </h2>

    <div v-if="fascia.length > 0" class="flex flex-none flex-col gap-1 border-b border-(--bd) p-2" data-test="giorno-fascia">
      <div v-for="f in fascia" :key="f.a.id" class="flex items-center gap-1 rounded-lg pr-1" :class="f.classi">
        <button
          type="button"
          class="flex min-w-0 flex-1 cursor-pointer items-center gap-1.5 rounded-lg px-3 py-1.5 text-left text-sm focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--ring)"
          :title="f.etichetta"
          :aria-label="f.etichetta"
          :data-test="`agenda-evento-${f.a.id}`"
          @click="emit('dettaglio', f.a)"
        >
          <component :is="f.icona" v-if="f.icona" :size="14" class="flex-none" aria-hidden="true" />
          <span class="truncate font-bold">{{ titolo(f.a) }}</span>
          <span class="flex-none">Tutto il giorno</span>
        </button>
        <AppuntamentoMenu :appuntamento="f.a" @azione="(azione) => emit('azione', f.a, azione)" />
      </div>
    </div>

    <div
      v-if="delGiorno.length === 0"
      class="flex flex-none flex-wrap items-center justify-between gap-3 border-b border-(--bd) bg-(--soft) px-5 py-3"
      data-test="agenda-giornata-libera"
    >
      <p v-if="filtroAttivo && !vuotoDavvero" class="text-sm text-(--fg3)">Nessun impegno di questo tipo. Gli altri impegni del giorno sono nascosti dal filtro.</p>
      <template v-else>
        <p class="font-heading text-base text-(--fg)">Nessun impegno</p>
        <Button size="sm" class="text-sm" @click="emit('nuovo', giorno)"><CalendarPlus :size="14" /> Nuovo appuntamento</Button>
      </template>
    </div>

    <div class="flex min-h-0 flex-1 flex-col lg:flex-row">
      <!-- Prima nel DOM: sotto i 1024 px sta sopra la linea oraria, da lì in su a destra. -->
      <DaFareOggi
        v-if="daFare.length > 0"
        :promemoria="daFare"
        :oggi="eOggi"
        class="max-h-40 flex-none overflow-y-auto border-b border-(--bd) lg:order-last lg:max-h-none lg:w-72 lg:border-b-0 lg:border-l"
        @azione="(a, azione) => emit('azione', a, azione)"
        @dettaglio="(a) => emit('dettaglio', a)"
      />

      <div ref="scorrimento" class="min-h-0 min-w-0 flex-1 overflow-auto" data-test="giorno-scorrimento">
        <div class="grid grid-cols-[56px_minmax(0,1fr)]">
          <div class="relative">
            <div v-for="h in ORE" :key="h" class="h-16 pr-2 pt-0.5 text-right text-sm font-semibold text-(--fg3)" :class="{ invisible: oraCoperta(h, adesso) }">
              {{ String(h).padStart(2, '0') }}:00
            </div>
            <div
              v-if="adesso"
              class="absolute right-0.5 z-10 -translate-y-1/2 rounded bg-(--danger) px-1 text-sm font-bold text-(--on-danger)"
              :style="{ top: `${adesso.top}px` }"
              data-test="giorno-ora-adesso"
            >
              {{ adesso.ora }}
            </div>
          </div>

          <div ref="colonna" class="relative isolate min-w-0 border-l border-(--bd)" :class="scuro ? 'bg-(--agenda-domenica)' : ''" data-test="giorno-colonna">
            <div v-for="h in ORE" :key="h" class="h-16 border-t border-(--div)" />
            <OrarioVuoto grande @scegli="(ora) => emit('nuovo', giorno, ora)" />

            <!-- :style solo per top/height/left/width: valori dinamici da posizioneEvento e dalle corsie (eccezione approvata); vale anche per la linea dell'ora corrente. -->
            <button
              v-for="l in fasceLibere"
              :key="l.ora"
              type="button"
              class="absolute inset-x-1 flex cursor-pointer items-center justify-center gap-1.5 rounded-lg border border-dashed border-(--fg4)/70 text-sm font-semibold text-(--fg3) hover:border-(--green) hover:text-(--green-d) focus-visible:outline-2 focus-visible:outline-(--ring)"
              :style="{ top: `${l.topPx + 2}px`, height: `${l.altezzaPx - 4}px`, ...(l.destra ? { right: l.destra } : {}) }"
              data-test="giorno-libero"
              @click="emit('nuovo', giorno, l.ora)"
            >
              {{ l.testo }}
              <Plus :size="14" class="flex-none" aria-hidden="true" />
            </button>

            <!-- I pulsanti qui dentro non crescono al tocco: un impegno di mezz'ora è alto 32 px. Le stesse azioni sono nel dettaglio. -->
            <!-- Il pulsante del dettaglio riempie il riquadro; «Avvia visita» e il menu gli stanno accanto, non dentro. -->
            <div
              v-for="e in eventi"
              :key="e.a.id"
              class="@container absolute scroll-mt-4 [--comando-sm:1.75rem] [--comando:2rem] focus-within:z-20!"
              :style="{ top: `${e.topPx}px`, height: `${e.altezzaPx}px`, ...e.posizione }"
              :data-test="`giorno-impegno-${e.a.id}`"
            >
              <button
                type="button"
                class="absolute inset-0 flex cursor-pointer flex-col overflow-hidden rounded-lg text-left text-sm ring-1 ring-(--surf) focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--ring)"
                :class="[
                  e.classi,
                  e.striscia ? 'items-center px-0' : 'px-2',
                  e.unaRiga ? 'justify-center' : 'justify-start pt-1.5',
                  // Il posto a destra è quello dei soli pulsanti visibili: ci sono da 9rem in su, il menu mai se basso.
                  e.striscia ? '' : e.avvia ? (e.basso ? '@[9rem]:pr-11 @[20rem]:pr-36' : '@[9rem]:pr-20 @[20rem]:pr-44') : e.basso ? '' : e.lato ? 'pr-10' : '@[9rem]:pr-10',
                ]"
                :title="e.etichetta"
                :aria-label="e.etichetta"
                :data-test="`agenda-evento-${e.a.id}`"
                @click="emit('dettaglio', e.a)"
              >
                <component :is="e.icona" v-if="e.striscia && e.icona" :size="14" class="flex-none" aria-hidden="true" />
                <span v-if="!e.striscia" class="flex w-full items-center gap-1.5 font-bold leading-4">
                  <Check v-if="e.spunta" :size="14" class="flex-none" aria-hidden="true" />
                  <CircleAlert v-if="e.sospeso" :size="14" class="flex-none text-(--warn-fg)" aria-hidden="true" data-test="segno-da-concludere" />
                  <component :is="e.icona" v-if="e.icona" :size="14" class="flex-none" aria-hidden="true" />
                  <!-- Nel riquadro stretto conta il nome: l'ora si legge già dalla griglia. -->
                  <span class="truncate"><span v-if="e.unaRiga" class="hidden @[9rem]:inline">{{ e.a.oraInizio }}&nbsp;</span>{{ e.unaRiga ? e.riga : titolo(e.a) }}</span>
                </span>
                <span v-if="!e.unaRiga && !e.striscia" class="mt-0.5 w-full truncate leading-4">{{ e.sotto }}</span>
              </button>

              <div
                v-if="!e.striscia"
                class="absolute right-1 flex items-center gap-1"
                :class="e.basso ? 'inset-y-0' : e.unaRiga ? 'top-1/2 -translate-y-1/2' : 'top-1'"
              >
                <Button
                  v-if="e.avvia"
                  type="button"
                  size="sm"
                  class="hidden text-sm @[9rem]:inline-flex"
                  :class="e.basso ? 'h-full py-0' : ''"
                  aria-label="Avvia visita"
                  title="Avvia visita"
                  data-test="giorno-avvia"
                  @click="emit('azione', e.a, 'AVVIA_VISITA')"
                >
                  <Play aria-hidden="true" /> <span class="hidden @[20rem]:inline">Avvia visita</span>
                </Button>
                <!-- In un riquadro stretto «Avvia» e il menu toglierebbero il nome: le stesse azioni sono nel dettaglio. -->
                <div v-if="!e.basso" :class="e.lato ? '' : 'hidden @[9rem]:block'">
                  <AppuntamentoMenu :appuntamento="e.a" @azione="(azione) => emit('azione', e.a, azione)" />
                </div>
              </div>
            </div>

            <div
              v-if="adesso"
              class="pointer-events-none absolute inset-x-0 z-10 h-0.5 bg-(--danger)"
              :style="{ top: `${adesso.top}px` }"
              data-test="giorno-linea-adesso"
            />
          </div>
        </div>
      </div>
    </div>
  </section>
</template>
