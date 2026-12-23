<script setup lang="ts">
import { computed } from 'vue'
import { Check, CircleAlert } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import type { Appuntamento } from '@/api/agenda'
import { useMomento } from '@/composables/useAdesso'
import { festivitaDelGiorno } from '@/utils/festivita'
import { coperturaIntera, eventiDelGiorno } from '@/utils/blocchi'
import { copre, fasceDellaSettimana } from '@/utils/fasceAgenda'
import { celleDelMese, minutiDaOra } from '@/utils/agenda'
import { aspettoEvento, classiImpegno, conSpunta, daConcludere, etichettaEvento, eVisitaAttiva, iconaTipo, titolo, type AspettoEvento } from '@/utils/agendaStile'

const props = defineProps<{ riferimento: string; appuntamenti: Appuntamento[] }>()
const emit = defineEmits<{ apriGiorno: [iso: string]; dettaglio: [appuntamento: Appuntamento] }>()

const NOMI_GIORNI = ['lun', 'mar', 'mer', 'gio', 'ven', 'sab', 'dom']
/** Righe per giorno, fasce comprese; quando non bastano l'ultima diventa «altri N». */
const MAX_RIGHE = 3
/** Sotto 768 px le righe diventano puntini, del colore del testo del tipo. */
const PUNTINI: Record<AspettoEvento, string> = {
  studio: 'bg-(--ev-studio-fg)',
  video: 'bg-(--ev-video-fg)',
  promemoria: 'bg-(--ev-promemoria-fg)',
  chiusura: 'bg-(--ev-chiusura-fg)',
  passato: 'bg-(--ev-passato-fg)',
  annullato: 'bg-(--bd2)',
}
/** Passate: lo stesso colore, tenue. Da concludere: un cerchietto ambra vuoto, diverso dal puntino dei promemoria. */
const PUNTINI_PASSATO: Record<Appuntamento['tipo'], string> = {
  VISITA_STUDIO: 'bg-(--ev-studio-fg)/45',
  VIDEOCONSULTO: 'bg-(--ev-video-fg)/45',
  PROMEMORIA: 'bg-(--ev-promemoria-fg)/45',
  BLOCCO: PUNTINI.passato,
}

const momento = useMomento()

/** Prima gli impegni con orario, in ordine, poi quelli senza. */
function perOrario(a: Appuntamento, b: Appuntamento): number {
  if (a.oraInizio === null || b.oraInizio === null) return Number(a.oraInizio === null) - Number(b.oraInizio === null)
  return minutiDaOra(a.oraInizio) - minutiDaOra(b.oraInizio)
}

function costruisciSettimana(giorni: string[]) {
  const blocchi = props.appuntamenti.filter((a) => a.tipo === 'BLOCCO')
  const fasce = fasceDellaSettimana(blocchi, giorni)
  const contenuti = giorni.map((iso, indice) => {
    const eventi = eventiDelGiorno(props.appuntamenti, iso)
    const coprenti = fasce.filter((f) => copre(f, indice))
    const righe = eventi.filter((e) => !coprenti.some((f) => f.a.id === e.id)).sort(perOrario)
    return { iso, eventi, coprenti, righe, totale: coprenti.length + righe.length }
  })
  // La terza riga è di una fascia solo se in nessuno dei suoi giorni serve per «altri N».
  const visibili = fasce.filter(
    (f) => f.riga < MAX_RIGHE - 1
      || (f.riga === MAX_RIGHE - 1 && contenuti.every((g, i) => !copre(f, i) || g.totale <= MAX_RIGHE)),
  )
  const spazi = Math.max(0, ...visibili.map((f) => f.riga + 1))

  const celle = contenuti.map(({ iso, eventi, coprenti, righe, totale }, indice) => {
    const fasceMostrate = coprenti.filter((f) => visibili.includes(f)).length
    const tutte = totale <= MAX_RIGHE && fasceMostrate === coprenti.length
    const mostrati = tutte ? righe : righe.slice(0, Math.max(MAX_RIGHE - 1 - fasceMostrate, 0))
    const festa = festivitaDelGiorno(iso)
    const visite = eventi.filter(eVisitaAttiva).length
    const promemoria = eventi.filter((a) => a.tipo === 'PROMEMORIA' && !a.fatto).length
    const indisponibilita = eventi.filter((a) => a.tipo === 'BLOCCO').length
    const eOggi = iso === momento.value.oggi
    return {
      iso,
      numero: Number(iso.slice(8)),
      eOggi,
      tenue: !iso.startsWith(props.riferimento.slice(0, 7)) || iso < momento.value.oggi,
      scura: indice >= 5 || blocchi.some((b) => coperturaIntera(b, iso)),
      festa,
      etichetta: [
        `Apri il giorno ${iso}`,
        festa,
        visite ? `${visite} ${visite === 1 ? 'visita' : 'visite'}` : null,
        promemoria ? `${promemoria} promemoria da fare` : null,
        indisponibilita ? `${indisponibilita} indisponibilità` : null,
      ].filter(Boolean).join(', '),
      mostrati,
      altri: totale - fasceMostrate - mostrati.length,
      puntini: righe.filter((a) => a.stato !== 'ANNULLATA').slice(0, MAX_RIGHE),
    }
  })
  return { chiave: giorni[0], celle, fasce: visibili, spazi }
}

const settimane = computed(() => {
  const giorni = celleDelMese(props.riferimento)
  return Array.from({ length: giorni.length / 7 }, (_, i) => costruisciSettimana(giorni.slice(i * 7, i * 7 + 7)))
})

/** Segni oltre al colore: la spunta non prende il posto dell'icona del tipo. */
const segni = (a: Appuntamento) => [conSpunta(a) ? Check : null, iconaTipo(a)].filter((s) => s !== null)
const aspetto = (a: Appuntamento) => classiImpegno(a, momento.value)
function puntino(a: Appuntamento): string {
  if (daConcludere(a, momento.value)) return 'size-2 border-[1.5px] border-(--warn-fg)'
  const tipo = aspettoEvento(a, momento.value)
  return `size-1.5 ${tipo === 'passato' ? PUNTINI_PASSATO[a.tipo] : PUNTINI[tipo]}`
}
</script>

<template>
  <!-- Bordo e raggio li mette il riquadro di AgendaView, che contiene anche la barra. -->
  <section class="bg-(--surf)" data-test="agenda-mese">
    <div class="grid grid-cols-7 border-b border-(--bd)">
      <div v-for="(nome, i) in NOMI_GIORNI" :key="nome" class="px-2.5 py-2 text-xs font-semibold text-(--fg3)" :class="{ 'bg-(--agenda-domenica)': i >= 5 }">
        {{ nome }}
      </div>
    </div>
    <div v-for="s in settimane" :key="s.chiave" class="relative border-b border-(--div) last:border-b-0">
      <div class="grid grid-cols-7">
        <!-- La cella è un div (non un button): al suo interno gli impegni sono pulsanti, niente pulsanti annidati. -->
        <div
          v-for="c in s.celle"
          :key="c.iso"
          class="flex min-h-16 min-w-0 cursor-pointer flex-col gap-0.5 border-r border-(--div) p-1 last:border-r-0 md:min-h-28 md:p-1.5"
          :class="c.scura ? 'bg-(--agenda-domenica) hover:brightness-95 dark:hover:brightness-110' : 'hover:bg-(--soft)'"
          :data-test="`mese-cella-${c.iso}`"
          @click="emit('apriGiorno', c.iso)"
        >
          <div class="flex h-6 min-w-0 items-center justify-center gap-1.5 md:justify-start">
            <button
              type="button"
              class="flex size-6 flex-none cursor-pointer items-center justify-center rounded-full text-xs font-bold focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-(--green)"
              :class="[
                c.eOggi ? 'bg-(--green) text-(--on-green)' : c.tenue ? 'text-(--fg3)' : 'text-(--fg)',
                // Sotto 768 px il nome della festività non c'è: resta il colore del numero.
                c.festa && !c.eOggi ? 'max-md:text-(--warn-fg)' : '',
              ]"
              :aria-label="c.etichetta"
              :aria-current="c.eOggi ? 'date' : undefined"
              :data-test="`mese-giorno-${c.iso}`"
              @click.stop="emit('apriGiorno', c.iso)"
            >
              {{ c.numero }}
            </button>
            <span v-if="c.festa" class="hidden min-w-0 truncate text-[11px] font-semibold text-(--warn-fg) md:block" :title="c.festa">{{ c.festa }}</span>
          </div>
          <div v-if="c.puntini.length" class="flex items-center justify-center gap-1 md:hidden" aria-hidden="true">
            <span v-for="a in c.puntini" :key="a.id" class="rounded-full" :class="puntino(a)" />
          </div>
          <!-- Posto delle fasce, uguale in tutta la settimana: gli impegni restano sotto. -->
          <div v-for="n in s.spazi" :key="n" class="hidden h-[18px] flex-none md:block" data-test="mese-spazio" />
          <button
            v-for="a in c.mostrati"
            :key="a.id"
            type="button"
            class="hidden h-[18px] w-full min-w-0 flex-none cursor-pointer items-center gap-1 rounded-[6px] px-1 text-left text-[11px] font-semibold focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green) md:flex"
            :class="aspetto(a)"
            :title="etichettaEvento(a, momento)"
            :aria-label="etichettaEvento(a, momento)"
            :data-test="`agenda-evento-${a.id}`"
            @click.stop="emit('dettaglio', a)"
          >
            <CircleAlert v-if="daConcludere(a, momento)" :size="11" class="flex-none text-(--warn-fg)" aria-hidden="true" data-test="segno-da-concludere" />
            <component :is="s" v-for="(s, i) in segni(a)" :key="i" :size="11" class="flex-none" aria-hidden="true" />
            <span class="min-w-0 truncate"><span v-if="a.oraInizio" class="font-bold tabular-nums">{{ `${a.oraInizio} ` }}</span>{{ titolo(a) }}</span>
          </button>
          <Button
            v-if="c.altri > 0"
            type="button"
            variant="ghost"
            size="xs"
            class="hidden h-[18px] justify-start px-1 text-[11px] font-bold text-(--fg3) md:inline-flex"
            data-test="mese-altri"
            @click.stop="emit('apriGiorno', c.iso)"
          >
            altri {{ c.altri }}
          </Button>
        </div>
      </div>
      <!-- Le chiusure, continue da un giorno all'altro, stanno sopra le celle, sotto il numero del giorno. -->
      <div v-if="s.fasce.length" class="pointer-events-none absolute inset-x-0 top-8 hidden auto-rows-[18px] grid-cols-7 gap-y-0.5 md:grid">
        <!-- :style solo per la posizione nella griglia, che dipende dai dati. -->
        <button
          v-for="f in s.fasce"
          :key="f.a.id"
          type="button"
          class="pointer-events-auto flex min-w-0 cursor-pointer items-center gap-1 px-1.5 text-left text-[11px] font-semibold focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green)"
          :class="[aspetto(f.a), f.continuaPrima ? '' : 'ml-1.5 rounded-l-[6px]', f.continuaDopo ? '' : 'mr-1.5 rounded-r-[6px]']"
          :style="{ gridColumn: `${f.daIndice + 1} / ${f.aIndice + 2}`, gridRow: f.riga + 1 }"
          :title="etichettaEvento(f.a, momento)"
          :aria-label="etichettaEvento(f.a, momento)"
          :data-test="`agenda-evento-${f.a.id}`"
          @click="emit('dettaglio', f.a)"
        >
          <component :is="s" v-for="(s, i) in segni(f.a)" :key="i" :size="11" class="flex-none" aria-hidden="true" />
          <span class="truncate">{{ titolo(f.a) }}</span>
        </button>
      </div>
    </div>
  </section>
</template>
