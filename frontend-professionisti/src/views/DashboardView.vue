<script setup lang="ts">
import { useAdesso, useMomento } from '@/composables/useAdesso'
import { computed, ref, onMounted, watch } from 'vue'
import { useMediaQuery } from '@vueuse/core'
import AppShell from '@/components/AppShell.vue'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import { archiviatiDaRivedere, type ArchiviatoDaRivedere, conteggioAttivi, cerca as cercaPazienti, dettaglio as dettaglioPaziente, type Paziente } from '@/api/pazienti'
import { elenco as elencoAgenda, type Appuntamento } from '@/api/agenda'
import { cerca as cercaPiani, type PianoAlimentareRigaLista } from '@/api/pianiAlimentari'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuTrigger, DropdownMenuContent, DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { Plus, ChevronDown, UserPlus, ClipboardPlus, CalendarPlus, CalendarDays, CalendarX2, ChevronRight, Play, Utensils, Video, StickyNote, RotateCcw } from '@lucide/vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import EliminaPazienteDialog from '@/components/pazienti/EliminaPazienteDialog.vue'
import ArchiviatiCard from '@/components/dashboard/ArchiviatiCard.vue'
import DaFareCard from '@/components/dashboard/DaFareCard.vue'
import type { GruppoDaFare } from '@/components/dashboard/daFare'
import ProteggiAccessoAvviso from '@/components/dashboard/ProteggiAccessoAvviso.vue'
import GiornataTimeline from '@/components/dashboard/GiornataTimeline.vue'
import ProssimiInFascia from '@/components/dashboard/ProssimiInFascia.vue'
import PrimoPazienteCard from '@/components/dashboard/PrimoPazienteCard.vue'
import SettimanaStrip from '@/components/dashboard/SettimanaStrip.vue'
import PazientiDaRichiamareCard from '@/components/dashboard/PazientiDaRichiamareCard.vue'
import { ETICHETTE_OBIETTIVO } from '@/utils/visita'
import { useAuthStore } from '@/stores/auth'
import { aggiungiGiorni, intervalloVisibile, minutiDaOra } from '@/utils/agenda'
import { daConcludere, eVisitaAttiva, nomePaziente, percorsoAvviaVisita } from '@/utils/agendaStile'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import { TONI_STATO } from '@/utils/toniStato'
import { riepilogoOggi } from '@/utils/riepilogoOggi'
import { AREA_PAZIENTE_ATTIVA } from '@/config/funzioni'

/** Numero massimo di visite nella card "Prossimi impegni". */
const MAX_PROSSIME_VISITE = 6
/** Righe per gruppo tra le cose da fare: oltre compare "Vedi tutti". */
const MAX_DA_FARE = 3
/** Quanto indietro si cercano le visite da concludere: oltre, di solito non servono più. */
const GIORNI_DA_CONCLUDERE = 30
/** «Senza piano»: solo chi è stato visitato da poco, gli altri stanno tra i pazienti da richiamare. */
const GIORNI_SENZA_PIANO = 60

/** Fin dove si cerca il prossimo impegno quando la settimana è finita. */
const GIORNI_PROSSIMO = 30

const auth = useAuthStore()
/** Sul telefono la fascia elenca i prossimi impegni e le visite da concludere salgono subito sotto. */
const telefono = useMediaQuery('(max-width: 639.98px)')
/** Come `xl` di Tailwind: sotto, una colonna sola e le cose da fare vengono prima dei pazienti da richiamare. */
const dueColonne = useMediaQuery('(min-width: 1280px)')
const adesso = useAdesso()
const pazientiAttivi = ref<number | null>(null)
/** Nessun paziente, nemmeno archiviato: un riquadro invita a creare il primo e quelli senza dati non si mostrano. */
const senzaPazienti = ref(false)
const erroreCaricamento = ref(false)
const erroreAgenda = ref(false)
const momento = useMomento()
/** Giorno corrente: a mezzanotte cambia e la pagina si ricarica (vedi `caricaTutto`). */
const oggi = computed(() => momento.value.oggi)
const settimanaCorrente = computed(() => intervalloVisibile('SETTIMANA', oggi.value))
const fineFinestraScadenze = computed(() => settimanaCorrente.value.a)
/** Appuntamenti da un mese fa alla domenica di questa settimana: una sola richiesta per la settimana e le visite da concludere. */
const agenda = ref<Appuntamento[] | null>(null)
/** Appuntamenti della settimana corrente, da lunedì a domenica (con le indisponibilità iniziate prima). */
const agendaSettimana = computed(() => agenda.value?.filter((a) => (a.dataFine ?? a.data) >= settimanaCorrente.value.da) ?? null)
/** Visite finite e mai registrate né annullate, dalla più recente. */
const visiteDaConcludere = computed<GruppoDaFare<Appuntamento>>(() => {
  if (!agenda.value) return { voci: null, totale: 0 }
  const voci = agenda.value
    .filter((a) => daConcludere(a, momento.value))
    .sort((x, y) => (y.data + (y.oraInizio ?? '')).localeCompare(x.data + (x.oraInizio ?? '')))
  return { voci, totale: voci.length }
})
const agendaOggi = computed(() => agendaSettimana.value?.filter((a) => a.data === oggi.value) ?? null)
const promemoriaDaFare = computed(() => agendaSettimana.value?.filter((a) => a.data >= oggi.value && a.tipo === 'PROMEMORIA' && !a.fatto) ?? [])
const pianiInBozza = ref<GruppoDaFare<PianoAlimentareRigaLista>>({ voci: [], totale: 0 })
const pianiInScadenza = ref<GruppoDaFare<PianoAlimentareRigaLista>>({ voci: [], totale: 0 })
const senzaPiano = ref<GruppoDaFare<Paziente>>({ voci: [], totale: 0 })
const senzaPianoDa = computed(() => aggiungiGiorni(oggi.value, -GIORNI_SENZA_PIANO))
const maiInvitati = ref<GruppoDaFare<Paziente>>({ voci: [], totale: 0 })
const archiviati = ref<GruppoDaFare<ArchiviatoDaRivedere>>({ voci: [], totale: 0 })
const caricamentoDaFare = ref(true)
const daFareInCaricamento = computed(() => caricamentoDaFare.value || (agenda.value === null && !erroreAgenda.value))
/** Non si è caricato nessun gruppo: lo dice una card sola. */
const daFareFallito = computed(() =>
  [visiteDaConcludere, senzaPiano, pianiInScadenza, pianiInBozza, ...(AREA_PAZIENTE_ATTIVA ? [maiInvitati] : [])].every((g) => g.value.voci === null))
const daFare = computed(() => ({
  daConcludere: visiteDaConcludere.value,
  senzaPiano: senzaPiano.value,
  senzaPianoDa: senzaPianoDa.value,
  inScadenza: pianiInScadenza.value,
  bozze: pianiInBozza.value,
  maiInvitati: maiInvitati.value,
  tuttoFallito: daFareFallito.value,
  caricamento: daFareInCaricamento.value,
  oggi: oggi.value,
  fineFinestraScadenze: fineFinestraScadenze.value,
}))

/** Tenuto o eliminato: esce dall'elenco senza ricaricare la pagina. */
function onArchiviatoRivisto(id: string) {
  const voci = archiviati.value.voci?.filter((p) => p.id !== id)
  if (voci) archiviati.value = { voci, totale: voci.length }
}

/** Annullato «Tieni»: torna al suo posto, dal più vecchio. */
function onArchiviatoRiproposto(p: ArchiviatoDaRivedere) {
  const altri = archiviati.value.voci?.filter(({ id }) => id !== p.id)
  if (altri) archiviati.value = { voci: [...altri, p].sort((x, y) => x.archiviatoIl.localeCompare(y.archiviatoIl)), totale: altri.length + 1 }
}

// La finestra sta qui e non nella card, che cambia posto con la larghezza: ruotando il telefono si chiuderebbe.
const daEliminare = ref<ArchiviatoDaRivedere | null>(null)
const eliminaAperta = ref(false)
const ripristinato = ref(false)
function onElimina(p: ArchiviatoDaRivedere) {
  daEliminare.value = p
  ripristinato.value = false
  eliminaAperta.value = true
}
// Ripristinato altrove: prima si legge la spiegazione, poi la riga sparisce.
watch(eliminaAperta, (aperta) => {
  if (!aperta && ripristinato.value && daEliminare.value) onArchiviatoRivisto(daEliminare.value.id)
})

/** Dopo "Invita" il paziente esce dal gruppo senza ricaricare la pagina. */
function onInvitato(id: string) {
  const g = maiInvitati.value
  if (!g.voci) return
  maiInvitati.value = { voci: g.voci.filter((p) => p.id !== id), totale: Math.max(g.totale - 1, 0) }
}

const visiteInArrivo = computed(() => {
  if (!agendaSettimana.value) return null
  return agendaSettimana.value
    .filter((a) => a.data >= oggi.value && eVisitaAttiva(a) && a.stato === 'PROGRAMMATA')
    // Una visita di oggi resta in lista (con "Avvia visita") finché non è finita, non solo finché non è iniziata:
    // chi apre la Dashboard alle 10:05 deve poter avviare la visita delle 10:00.
    .filter((a) => a.data !== oggi.value || a.oraInizio === null || minutiDaOra(a.oraInizio) + (a.durataMinuti ?? 60) > momento.value.minuti)
    .sort((x, y) => (x.data + (x.oraInizio ?? '')).localeCompare(y.data + (y.oraInizio ?? '')))
})
const prossimeVisite = computed(() => visiteInArrivo.value?.slice(0, MAX_PROSSIME_VISITE) ?? null)

/** Per la fascia sul telefono: visite non finite e promemoria con un orario ancora da venire. */
function daFascia(eventi: Appuntamento[]): Appuntamento[] {
  return eventi
    .filter((a) => a.oraInizio !== null && (a.tipo !== 'PROMEMORIA' || a.data !== oggi.value || minutiDaOra(a.oraInizio) > momento.value.minuti))
    .sort((x, y) => (x.data + x.oraInizio).localeCompare(y.data + y.oraInizio))
}
const inArrivo = computed(() => daFascia([...(visiteInArrivo.value ?? []), ...promemoriaDaFare.value]))
const impegniOggi = computed(() => inArrivo.value.filter((a) => a.data === oggi.value))
const oltreSettimana = ref<Appuntamento | null>(null)
const successivo = computed(() => inArrivo.value.find((a) => a.data > oggi.value) ?? oltreSettimana.value)
// Settimana finita: il prossimo impegno sta oltre domenica e si chiede solo qui.
watch(
  () => (telefono.value && agenda.value && !inArrivo.value.length ? settimanaCorrente.value.a : null),
  async (domenica) => {
    oltreSettimana.value = null
    if (!domenica) return
    try {
      const eventi = await elencoAgenda(aggiungiGiorni(domenica, 1), aggiungiGiorni(domenica, GIORNI_PROSSIMO))
      if (domenica !== settimanaCorrente.value.a) return
      oltreSettimana.value = daFascia(eventi.filter((a) => (eVisitaAttiva(a) && a.stato === 'PROGRAMMATA') || (a.tipo === 'PROMEMORIA' && !a.fatto)))[0] ?? null
    } catch {
      // Senza il prossimo impegno la fascia resta con il solo riepilogo.
    }
  },
)

/** I promemoria da fare condividono la sequenza delle visite, senza incidere sul limite delle visite. */
const gruppiAgenda = computed(() => {
  if (!prossimeVisite.value) return null
  const eventi = [...prossimeVisite.value, ...promemoriaDaFare.value].sort((x, y) =>
    x.data.localeCompare(y.data) || (x.oraInizio ?? '24:00').localeCompare(y.oraInizio ?? '24:00'),
  )
  const gruppi: { data: string; eventi: Appuntamento[] }[] = []
  for (const evento of eventi) {
    const ultimo = gruppi[gruppi.length - 1]
    if (ultimo?.data === evento.data) ultimo.eventi.push(evento)
    else gruppi.push({ data: evento.data, eventi: [evento] })
  }
  return gruppi
})

/** Con la lista vuota: «altro» si dice solo se in settimana qualcosa c'è già stato. */
const settimanaConImpegni = computed(() => !!agendaSettimana.value?.some((a) => eVisitaAttiva(a) || a.tipo === 'PROMEMORIA'))

/** La prima visita di oggi ancora da fare: solo la sua «Avvia visita» è piena, le altre hanno il bordo. */
const primaDaAvviare = computed(() => prossimeVisite.value?.find((v) => v.data === oggi.value && v.pazienteId)?.id)

/** Visite della settimana corrente, le stesse contate nella striscia. */
const visiteSettimana = computed(() => {
  if (!agendaSettimana.value) return null
  return agendaSettimana.value.filter(eVisitaAttiva).length
})

/**
 * Contesto dei pazienti delle prossime visite (obiettivo, piano): quello che serve per prepararsi.
 * Una richiesta per paziente; se una fallisce la riga resta senza contesto.
 */
const pazientiVisite = ref<Record<string, Paziente>>({})
/** Pazienti già chiesti dall'ultimo caricamento dell'agenda: chi subentra in lista si chiede una volta sola. */
const contestoRichiesto = new Set<string>()
const idPazientiVisite = computed(() => (prossimeVisite.value ?? []).map((v) => v.pazienteId).filter(Boolean).join(','))
async function caricaContestoPazienti() {
  const richiesta = richiestaAgenda
  const ids = idPazientiVisite.value.split(',').filter((id) => id && !contestoRichiesto.has(id))
  await Promise.allSettled(
    [...new Set(ids)].map(async (id) => {
      contestoRichiesto.add(id)
      const paziente = await dettaglioPaziente(id)
      if (paziente && richiesta === richiestaAgenda) pazientiVisite.value = { ...pazientiVisite.value, [id]: paziente }
    }),
  )
}
// La stringa cambia solo quando cambiano i pazienti in lista, non a ogni minuto.
watch(idPazientiVisite, caricaContestoPazienti)

function obiettivoPaziente(id: string | null): string | null {
  const p = id ? pazientiVisite.value[id] : undefined
  return p?.obiettivoUltimaVisita ? ETICHETTE_OBIETTIVO[p.obiettivoUltimaVisita] : null
}

/** "Ultima visita 25 nov", oppure "Prima visita" se il paziente non ne ha ancora: dice a che punto è il percorso. */
function ultimaVisitaPaziente(id: string | null): string | null {
  const p = id ? pazientiVisite.value[id] : undefined
  if (!p) return null
  return p.dataUltimaVisita ? `Ultima visita ${formattaDataItalianaConMese(p.dataUltimaVisita).slice(0, 6)}` : 'Prima visita'
}

/** Stato del piano più recente, nei toni di stato comuni: bozza da completare, attivo, oppure nessun piano. */
function pianoPaziente(id: string | null): { testo: string; classi: string } | null {
  const p = id ? pazientiVisite.value[id] : undefined
  if (!p) return null
  if (p.pianoStato === 'BOZZA') return { testo: 'Piano in bozza', classi: TONI_STATO.daFare }
  if (p.pianoStato === 'ATTIVO') {
    return { testo: p.pianoDataFine ? `Piano fino ${conArticolo('al', formattaDataItalianaConMese(p.pianoDataFine).slice(0, 6))}` : 'Piano attivo', classi: TONI_STATO.attivo }
  }
  return { testo: 'Nessun piano attivo', classi: TONI_STATO.neutro }
}

function etichettaGiorno(iso: string): string {
  if (iso === oggi.value) return 'Oggi'
  if (iso === aggiungiGiorni(oggi.value, 1)) return 'Domani'
  const giorno = new Intl.DateTimeFormat('it-IT', { weekday: 'short', timeZone: 'UTC' }).format(new Date(`${iso}T12:00:00Z`))
  return `${giorno.replace(/^./, (c) => c.toUpperCase())} ${formattaDataItalianaConMese(iso).slice(0, 6)}`
}

const formatoData = new Intl.DateTimeFormat('it-IT', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })
const dataOggi = computed(() => formatoData.format(adesso.value).replace(/^./, (c) => c.toUpperCase()))

const riepilogo = computed(() => (agendaOggi.value ? riepilogoOggi(agendaOggi.value, adesso.value) : null))

const mostraImpegni = computed(() => !senzaPazienti.value || erroreAgenda.value || !!gruppiAgenda.value?.length)

/** Pagina della ricerca → gruppo di "Da fare"; una risposta mancante o senza contenuto vale come errore del gruppo. */
function gruppo<T>(esito: PromiseSettledResult<{ contenuto: T[]; totaleElementi: number } | undefined>): GruppoDaFare<T> {
  if (esito.status !== 'fulfilled' || !esito.value?.contenuto) return { voci: null, totale: 0 }
  return { voci: esito.value.contenuto, totale: esito.value.totaleElementi }
}

// Numero dell'ultima richiesta di ogni blocco: l'esito di una superata (partita prima del cambio di giorno) si ignora.
let richiestaConteggio = 0
let richiestaAgenda = 0
let richiestaDaFare = 0

/** Con tutti i pazienti archiviati non è un primo accesso. Se non si riesce a saperlo, resta la Dashboard normale. */
async function haArchiviati(): Promise<boolean> {
  try {
    return (await cercaPazienti({ archiviato: true, dimensione: 1 })).totaleElementi > 0
  } catch {
    return true
  }
}

async function caricaConteggio() {
  const richiesta = ++richiestaConteggio
  erroreCaricamento.value = false
  try {
    const conteggio = await conteggioAttivi()
    const nessuno = conteggio === 0 && !(await haArchiviati())
    if (richiesta !== richiestaConteggio) return
    pazientiAttivi.value = conteggio
    senzaPazienti.value = nessuno
  } catch (causa) {
    if (richiesta !== richiestaConteggio) return
    erroreCaricamento.value = true
  }
}

async function caricaAgenda() {
  const richiesta = ++richiestaAgenda
  erroreAgenda.value = false
  try {
    const appuntamenti = await elencoAgenda(aggiungiGiorni(oggi.value, -GIORNI_DA_CONCLUDERE), settimanaCorrente.value.a)
    if (richiesta !== richiestaAgenda) return
    agenda.value = appuntamenti
    // Con l'agenda si rilegge anche il contesto di tutti.
    contestoRichiesto.clear()
    await caricaContestoPazienti()
  } catch (causa) {
    if (richiesta !== richiestaAgenda) return
    agenda.value = null
    erroreAgenda.value = true
  }
}

/** Le liste di "Da fare" si caricano insieme; una che fallisce non blocca le altre. */
async function caricaDaFare() {
  const richiesta = ++richiestaDaFare
  const [scadenza, bozze, inviti, visitati, vecchi] = await Promise.allSettled([
    cercaPiani({ stato: 'ATTIVO', dataFineDa: oggi.value, dataFineA: fineFinestraScadenze.value, ordinaPer: 'dataFine', direzione: 'asc', dimensione: MAX_DA_FARE }),
    cercaPiani({ stato: 'BOZZA', ordinaPer: 'aggiornatoIl', direzione: 'desc', dimensione: MAX_DA_FARE }),
    // Senza area paziente gli inviti non si mostrano: niente richiesta.
    AREA_PAZIENTE_ATTIVA
      ? cercaPazienti({ statoAccount: 'MAI_INVITATO', archiviato: false, ordinaPer: 'cognome', direzione: 'asc', dimensione: MAX_DA_FARE })
      : Promise.resolve<{ contenuto: Paziente[]; totaleElementi: number }>({ contenuto: [], totaleElementi: 0 }),
    cercaPazienti({ senzaPiano: true, dataUltimaVisitaDa: senzaPianoDa.value, archiviato: false, ordinaPer: 'dataUltimaVisita', direzione: 'desc', dimensione: MAX_DA_FARE }),
    archiviatiDaRivedere(),
  ])
  if (richiesta !== richiestaDaFare) return
  pianiInScadenza.value = gruppo(scadenza)
  pianiInBozza.value = gruppo(bozze)
  maiInvitati.value = gruppo(inviti)
  senzaPiano.value = gruppo(visitati)
  const elenco = vecchi.status === 'fulfilled' && Array.isArray(vecchi.value) ? vecchi.value : null
  archiviati.value = { voci: elenco, totale: elenco?.length ?? 0 }
  caricamentoDaFare.value = false
}

/** Le visite da concludere vengono dall'agenda: se è caduta anche quella si rilegge con il resto. */
function riprovaDaFare() {
  caricamentoDaFare.value = true
  void caricaDaFare()
  if (erroreAgenda.value) void caricaAgenda()
}

// I tre blocchi sono indipendenti: si caricano in parallelo, non uno dopo l'altro.
function caricaTutto() {
  return Promise.all([caricaConteggio(), caricaAgenda(), caricaDaFare()])
}
onMounted(caricaTutto)
// Al cambio di giorno i dati già a video restano finché non arrivano i nuovi.
watch(oggi, caricaTutto)
</script>

<template>
  <AppShell>
    <!-- Banner d'apertura: l'unico blocco pieno della pagina, con il lime solo sull'azione principale. -->
    <section
      class="rounded-2xl border border-(--hero-d) bg-(--hero) px-6 py-5 text-(--on-hero)"
      data-test="dashboard-hero"
    >
      <div class="flex flex-wrap items-start justify-between gap-4">
        <div class="min-w-60 flex-1">
          <div class="flex flex-wrap items-baseline gap-x-3">
            <h1 class="font-heading text-3xl">Ciao, {{ auth.professionista?.nome }}</h1>
            <p class="text-sm text-(--on-hero-2)">{{ dataOggi }}</p>
          </div>
          <div v-if="riepilogo" class="mt-1.5 flex flex-wrap items-baseline gap-x-3">
            <p class="text-[15px] font-semibold" data-test="dashboard-riepilogo">{{ riepilogo.frase }}</p>
            <p v-if="riepilogo.prossima && !telefono" class="text-sm text-(--on-hero-2)" data-test="dashboard-prossima">
              Prossima visita alle {{ riepilogo.prossima.oraInizio }}, {{ nomePaziente(riepilogo.prossima) }}
            </p>
          </div>
        </div>

        <div class="flex flex-wrap items-center gap-2">
          <!-- Senza pazienti niente lime: l'azione principale è «Nuovo paziente», nel riquadro sotto. -->
          <Button as-child :variant="senzaPazienti ? 'hero' : 'accent'">
            <router-link to="/agenda" data-test="dashboard-apri-agenda">
              <CalendarDays :size="16" />
              Apri l'agenda
            </router-link>
          </Button>

          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="hero" class="group">
                <Plus :size="16" />
                Nuovo
                <ChevronDown :size="14" class="transition-transform duration-200 group-data-[state=open]:rotate-180" />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" class="w-64 p-1.5">
              <DropdownMenuItem as-child class="gap-2 px-2.5 py-1.5 cursor-pointer">
                <router-link to="/pazienti/nuovo">
                  <UserPlus :size="16" />
                  Nuovo paziente
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child class="gap-2 px-2.5 py-1.5 cursor-pointer">
                <router-link to="/agenda?nuovo=visita">
                  <CalendarPlus :size="16" />
                  Nuovo appuntamento
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child class="gap-2 px-2.5 py-1.5 cursor-pointer">
                <router-link to="/pazienti/visite/nuova">
                  <ClipboardPlus :size="16" />
                  Nuova visita
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child class="gap-2 px-2.5 py-1.5 cursor-pointer">
                <router-link to="/piani-alimentari/nuovo">
                  <Utensils :size="16" />
                  Nuovo piano
                </router-link>
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </div>

      <template v-if="agendaSettimana">
        <ProssimiInFascia v-if="telefono" :impegni="impegniOggi" :successivo="successivo" :momento="momento" :etichetta-giorno="etichettaGiorno" />
        <GiornataTimeline v-else :appuntamenti="agendaSettimana" :momento="momento" />
      </template>
    </section>

    <ProteggiAccessoAvviso v-if="!telefono" class="mt-4" />

    <PrimoPazienteCard v-if="telefono && senzaPazienti" class="mt-4" />
    <DaFareCard v-else-if="telefono" class="mt-4" parte="visite" v-bind="daFare" @riprova="riprovaDaFare" />

    <!-- La settimana a colpo d'occhio, subito sotto il saluto: ogni giorno apre l'agenda su quella data. -->
    <SettimanaStrip class="mt-4" :oggi="oggi" :appuntamenti="agendaSettimana" :errore="erroreAgenda" />

    <PrimoPazienteCard v-if="!telefono && senzaPazienti" class="mt-4" />

    <div v-if="mostraImpegni" class="mt-4 grid grid-cols-1 gap-4 xl:items-start" :class="{ 'xl:grid-cols-[minmax(0,1fr)_340px]': !senzaPazienti }">
      <div class="min-w-0 space-y-4">
        <!-- Protagonista della pagina: l'unico riquadro con elevazione (senza pazienti lo è l'invito). -->
        <section class="overflow-clip rounded-2xl border border-(--bd) bg-(--surf)" :class="{ 'shadow-(--elev)': !senzaPazienti }" data-test="dashboard-prossime-visite">
          <header class="flex items-baseline justify-between gap-3 px-5 pt-4 pb-3">
            <h2 class="font-heading text-lg text-(--fg)">Prossimi impegni</h2>
            <Button as-child variant="ghost-primary" size="sm" class="group font-semibold">
              <router-link to="/agenda">Vedi l'agenda <ChevronRight aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:translate-x-0.5" /></router-link>
            </Button>
          </header>
          <div v-if="erroreAgenda" class="flex flex-wrap items-center justify-between gap-2 px-5 pb-5">
            <p class="text-sm text-(--fg3)" role="status">Non è stato possibile caricare l'agenda.</p>
            <Button type="button" variant="neutral" size="sm" aria-label="Riprova a caricare gli impegni" @click="caricaAgenda"><RotateCcw /> Riprova</Button>
          </div>
          <CaricamentoLista v-else-if="gruppiAgenda === null" etichetta="Caricamento degli impegni" :righe="3" />
          <StatoVuoto
            v-else-if="gruppiAgenda.length === 0"
            compatto
            :icona="CalendarX2"
            :titolo="settimanaConImpegni ? 'Nessun altro impegno questa settimana' : 'Nessun impegno questa settimana'"
            testo="Le visite e i promemoria da fare in agenda compaiono qui."
          >
            <Button as-child size="sm">
              <router-link to="/agenda?nuovo=visita" data-test="dashboard-fissa-appuntamento"><CalendarPlus :size="14" /> Nuovo appuntamento</router-link>
            </Button>
          </StatoVuoto>
          <!-- Raggruppate per giorno; ogni riga dice anche obiettivo e stato del piano, per prepararsi alla visita. -->
          <div v-else class="border-t border-(--div)">
            <section v-for="g in gruppiAgenda" :key="g.data" :aria-label="etichettaGiorno(g.data)">
              <h3 class="border-b border-(--div) bg-(--soft) px-5 py-1.5 text-xs font-semibold text-(--fg2)">{{ etichettaGiorno(g.data) }}</h3>
              <ul class="divide-y divide-(--div)">
                <li v-for="v in g.eventi" :key="v.id" class="group flex items-center transition-colors hover:bg-(--hover)">
                  <router-link
                    :to="{ path: '/agenda', query: { evento: v.id, data: v.data } }"
                    class="flex min-w-0 flex-1 items-center gap-3 py-3 pl-5 sm:gap-4"
                    :class="v.tipo !== 'PROMEMORIA' && v.data === oggi && v.pazienteId ? 'pr-2' : 'pr-5'"
                  >
                    <span class="w-12 shrink-0 text-sm font-semibold tabular-nums text-(--green-d)">{{ v.oraInizio ?? '—' }}</span>
                    <div v-if="v.tipo === 'PROMEMORIA'" class="min-w-0 flex-1">
                      <p class="wrap-break-word text-sm font-semibold text-(--green-d)">{{ v.testo || 'Promemoria' }}</p>
                      <p class="flex items-center gap-1 text-xs text-(--fg3)">
                        <StickyNote :size="14" aria-hidden="true" /> {{ v.oraInizio ? 'Promemoria' : 'Promemoria senza orario' }}
                      </p>
                    </div>
                    <div v-else class="min-w-0 flex-1">
                      <p class="truncate text-sm font-semibold text-(--green-d)">{{ nomePaziente(v) || 'Visita' }}</p>
                      <p class="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1 text-xs text-(--fg3)">
                        <span v-if="obiettivoPaziente(v.pazienteId)">{{ obiettivoPaziente(v.pazienteId) }}</span>
                        <span v-if="ultimaVisitaPaziente(v.pazienteId)">{{ ultimaVisitaPaziente(v.pazienteId) }}</span>
                        <span
                          v-if="pianoPaziente(v.pazienteId)"
                          class="inline-flex shrink-0 whitespace-nowrap rounded-full px-2 py-px text-[11px] font-bold"
                          :class="pianoPaziente(v.pazienteId)!.classi"
                          data-test="dashboard-visita-piano"
                        >{{ pianoPaziente(v.pazienteId)!.testo }}</span>
                        <span v-if="v.testo" class="min-w-0 wrap-break-word">{{ v.testo }}</span>
                      </p>
                    </div>
                    <span v-if="v.tipo === 'VIDEOCONSULTO'" class="inline-flex shrink-0 items-center gap-1 text-xs text-(--fg3)">
                      <Video :size="14" aria-hidden="true" /> <span class="max-sm:sr-only">Videoconsulto</span>
                    </span>
                    <!-- Sotto 640 px accanto ad «Avvia visita» non c'è posto: la freccia toglierebbe spazio al nome. -->
                    <ChevronRight :size="16" aria-hidden="true" class="shrink-0 text-(--fg4) transition-transform duration-150 motion-safe:group-hover:translate-x-0.5" :class="v.tipo !== 'PROMEMORIA' && v.data === oggi && v.pazienteId ? 'max-sm:hidden' : ''" />
                  </router-link>
                  <!-- Le visite di oggi si avviano da qui: stesso flusso di "Avvia visita" in agenda (l'appuntamento si conclude al salvataggio). -->
                  <Button v-if="v.tipo !== 'PROMEMORIA' && v.data === oggi && v.pazienteId" as-child :variant="v.id === primaDaAvviare ? 'default' : 'neutral'" size="sm" class="mr-5 shrink-0">
                    <router-link :to="percorsoAvviaVisita(v, oggi)" data-test="dashboard-avvia-visita">
                      <Play :size="14" /> Avvia visita
                    </router-link>
                  </Button>
                </li>
              </ul>
            </section>
          </div>
        </section>

        <DaFareCard v-if="!senzaPazienti && !dueColonne" :parte="telefono ? 'resto' : undefined" v-bind="daFare" @invitato="onInvitato" @riprova="riprovaDaFare" />
        <PazientiDaRichiamareCard v-if="!senzaPazienti" :oggi="oggi" />
        <ArchiviatiCard v-if="!senzaPazienti && dueColonne" :archiviati="archiviati" :senza-errore="daFareInCaricamento || daFareFallito" @archiviato-rivisto="onArchiviatoRivisto" @archiviato-riproposto="onArchiviatoRiproposto" @elimina="onElimina" @riprova="riprovaDaFare" />
      </div>

      <div v-if="!senzaPazienti" class="space-y-4">
        <!-- Contatori di contesto: appoggiati allo sfondo, senza riquadro, per non competere con gli impegni. -->
        <div class="grid grid-cols-2 divide-x divide-(--bd) px-1">
          <div class="pr-4">
            <p class="text-xs font-semibold text-(--fg3)">Pazienti attivi</p>
            <div v-if="pazientiAttivi === null && !erroreCaricamento" role="status" class="mt-1 flex h-9 items-center">
              <span class="sr-only">Caricamento del conteggio dei pazienti</span>
              <div aria-hidden="true" class="h-7 w-12 rounded bg-(--hover) motion-safe:animate-pulse" />
            </div>
            <p v-else class="mt-1 font-heading text-4xl leading-none text-(--green-d) tabular-nums">
              {{ erroreCaricamento ? '—' : pazientiAttivi }}
            </p>
            <div v-if="erroreCaricamento" class="mt-2 space-y-2">
              <p class="text-xs text-(--fg3)" role="status">Conteggio non disponibile.</p>
              <Button type="button" variant="neutral" size="sm" aria-label="Riprova a caricare il conteggio dei pazienti" @click="caricaConteggio"><RotateCcw /> Riprova</Button>
            </div>
          </div>
          <div class="pl-5">
            <p class="text-xs font-semibold text-(--fg3)">Visite lun-dom</p>
            <div v-if="visiteSettimana === null && !erroreAgenda" role="status" class="mt-1 flex h-9 items-center">
              <span class="sr-only">Caricamento del conteggio delle visite</span>
              <div aria-hidden="true" class="h-7 w-12 rounded bg-(--hover) motion-safe:animate-pulse" />
            </div>
            <p v-else class="mt-1 font-heading text-4xl leading-none text-(--green-d) tabular-nums" data-test="dashboard-visite-settimana">
              {{ erroreAgenda ? '—' : visiteSettimana }}
            </p>
            <p class="mt-1 text-xs text-(--fg3)">Programmate e concluse</p>
          </div>
        </div>

        <DaFareCard v-if="dueColonne" v-bind="daFare" @invitato="onInvitato" @riprova="riprovaDaFare" />
        <ArchiviatiCard v-if="!dueColonne" :archiviati="archiviati" :senza-errore="daFareInCaricamento || daFareFallito" @archiviato-rivisto="onArchiviatoRivisto" @archiviato-riproposto="onArchiviatoRiproposto" @elimina="onElimina" @riprova="riprovaDaFare" />
      </div>
    </div>

    <ProteggiAccessoAvviso v-if="telefono" class="mt-4" />

    <EliminaPazienteDialog v-if="daEliminare" v-model:open="eliminaAperta" :paziente="daEliminare" @eliminato="onArchiviatoRivisto(daEliminare.id)" @ripristinato="ripristinato = true" />
  </AppShell>
</template>
