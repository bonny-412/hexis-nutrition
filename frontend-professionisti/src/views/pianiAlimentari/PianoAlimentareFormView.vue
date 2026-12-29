<script setup lang="ts">
import { ORIGINE_TDEE } from '@/utils/pianoAlimentare'
import { LIMITI_CAMPI } from '@/config/limitiCampi'
import ContatoreCaratteri from '@/components/form/ContatoreCaratteri.vue'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import { scorriAlPrimoErrore } from '@/utils/form'
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useIntersectionObserver } from '@vueuse/core'
import { toast } from 'vue-sonner'
import AppShell from '@/components/AppShell.vue'
import SelezionaPazienteCombobox from '@/components/pazienti/SelezionaPazienteCombobox.vue'
import AggiungiAlimentoDialog from '@/components/pianiAlimentari/AggiungiAlimentoDialog.vue'
import RigaGiornoPiano from '@/components/pianiAlimentari/RigaGiornoPiano.vue'
import RigaGiornoSottile from '@/components/pianiAlimentari/RigaGiornoSottile.vue'
import SettimanaPiano from '@/components/pianiAlimentari/SettimanaPiano.vue'
import SostituisciAlimentoDialog from '@/components/pianiAlimentari/SostituisciAlimentoDialog.vue'
import { Button } from '@/components/ui/button'
import BarraAzioniForm from '@/components/form/BarraAzioniForm.vue'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import { DatePicker } from '@/components/ui/date-picker'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogCancel,
  AlertDialogAction,
} from '@/components/ui/alert-dialog'
import { dettaglio as dettaglioPaziente, visite, type Paziente, type Visita } from '@/api/pazienti'
import { ETICHETTE_OBIETTIVO } from '@/utils/visita'
import {
  crea, dettaglio, aggiorna, attiva as attivaApi, ConflittoPianoError, elimina as eliminaApi, cerca as cercaPiani, noteDelPiano,
  type FormulaBmr, type PianoAlimentare, type NotaPiano, type StatoPiano, type ModalitaPiano, type GiornoSettimana, type TipoPasto,
} from '@/api/pianiAlimentari'
import { ApiError, ErroreRete } from '@/api/client'
import ErroreLista from '@/components/liste/ErroreLista.vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import { creazioneRipetibile } from '@/utils/creazioneRipetibile'
import { messaggioErroreSalvataggio } from '@/utils/erroreSalvataggio'
import {
  filtraDecimaleItaliano, filtraKcal, kcalPerCampo, numeroItalianoOpzionale, bloccaTastoNonNumerico, bloccaTastoNonIntero,
  erroreDataInizioPiano, erroreDataFinePiano, erroreObiettivoKcal, erroreGrammiPorzione,
} from '@/utils/validators'
import { conArticolo, formattaDataItalianaConMese, fraseUltimoSalvataggio } from '@/utils/data'
import { ArrowLeft, ArrowLeftRight, CalendarRange, CircleCheck, Copy, CopyCheck, LogOut, MoreHorizontal, Pencil, Plus, Printer, Repeat, SearchX, StickyNote, Trash2, X } from '@lucide/vue'
import PianoNoteSheet from '@/components/pianiAlimentari/PianoNoteSheet.vue'
import PianoStampa from '@/components/pianiAlimentari/PianoStampa.vue'
import { useAuthStore } from '@/stores/auth'
import { DropdownMenu, DropdownMenuTrigger, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { portaFuoco } from '@/utils/fuoco'
import { nomeAlimentoLeggibile } from '@/utils/testo'
import { applicaSostituzione, stessoAlimento } from '@/utils/sostituzioneAlimento'
import type { DatiAlimentoRiga, ValoreMantenuto } from '@/utils/sostituzioneAlimento'
import type { GiornoDelPiano } from '@/utils/settimanaPiano'
import { inizialiPaziente } from '@/utils/paziente'
import { TONI_STATO } from '@/utils/toniStato'
import { useConfermaUscita } from '@/composables/useConfermaUscita'

function oggiIso(): string {
  const oggi = new Date()
  const anno = oggi.getFullYear()
  const mese = String(oggi.getMonth() + 1).padStart(2, '0')
  const giorno = String(oggi.getDate()).padStart(2, '0')
  return `${anno}-${mese}-${giorno}`
}

const ETICHETTA_MODALITA: Record<ModalitaPiano, string> = {
  PASTI: 'Piano con pasti',
  MACRO: 'Macronutrienti',
  ESEMPI: 'Esempi intercambiabili',
}

// Calorie giornaliere suggerite prima ancora che il piano esista sul server: il TDEE salvato con
// l'ultima visita, come fa il backend. Le visite più vecchie non ce l'hanno: per quelle, stessa
// formula di CalcolatoreTdee.java (Katch-McArdle se si conosce la massa magra
// dell'ultima visita, altrimenti Mifflin-St Jeor su peso/altezza/età). Una volta salvato il
// piano, il valore mostrato è invece quello calcolato dal backend (fonte di verità).
const OBIETTIVI_ESCLUSI_SUGGERIMENTO: Visita['obiettivo'][] = ['PATOLOGIA_CLINICA', 'GRAVIDANZA_ALLATTAMENTO']
const FATTORI_ATTIVITA: Record<NonNullable<Paziente['stileDiVita']>, number> = {
  SEDENTARIO: 1.2, POCO_ATTIVO: 1.375, ATTIVO: 1.55, MOLTO_ATTIVO: 1.725, ESTREMAMENTE_ATTIVO: 1.9,
}
const FATTORE_ATTIVITA_DEFAULT = 1.375

function calcolaEtaAnni(dataNascita: string, dataVisita: string): number {
  const nascita = new Date(dataNascita)
  const visita = new Date(dataVisita)
  let eta = visita.getFullYear() - nascita.getFullYear()
  const compleannoNonAncoraRaggiunto =
    visita.getMonth() < nascita.getMonth() ||
    (visita.getMonth() === nascita.getMonth() && visita.getDate() < nascita.getDate())
  if (compleannoNonAncoraRaggiunto) eta -= 1
  return eta
}

function calcolaSuggerimentoTdee(paziente: Paziente, visita: Visita): { kcal: number; formula: FormulaBmr; sottoSoglia: boolean } | null {
  if (!paziente.dataNascita || OBIETTIVI_ESCLUSI_SUGGERIMENTO.includes(visita.obiettivo)) return null
  const sogliaMinima = paziente.sesso === 'F' ? 1200 : 1500
  if (visita.tdee) {
    const kcal = Math.round(visita.tdee.tdeeKcal)
    return { kcal, formula: visita.tdee.formula, sottoSoglia: kcal < sogliaMinima }
  }

  let bmr: number
  let formula: FormulaBmr
  if (visita.plicometria?.massaMagraKg != null) {
    bmr = 370 + 21.6 * visita.plicometria.massaMagraKg
    formula = 'KATCH_MCARDLE'
  } else {
    const eta = calcolaEtaAnni(paziente.dataNascita, visita.dataVisita)
    const correzioneSesso = paziente.sesso === 'M' ? 5 : paziente.sesso === 'F' ? -161 : -78
    bmr = 10 * visita.pesoKg + 6.25 * visita.altezzaCm - 5 * eta + correzioneSesso
    formula = 'MIFFLIN_ST_JEOR'
  }
  const fattoreAttivita = paziente.stileDiVita ? FATTORI_ATTIVITA[paziente.stileDiVita] : FATTORE_ATTIVITA_DEFAULT
  const kcal = Math.round(bmr * fattoreAttivita)
  return { kcal, formula, sottoSoglia: kcal < sogliaMinima }
}

const route = useRoute()
const router = useRouter()

const pianoIdRoute = route.params.id as string | undefined
const pazienteIdQuery = route.query.pazienteId as string | undefined
// Presente solo aprendo "Nuovo piano" da "Duplica": il contenuto di quel piano precompila la pagina,
// ma il nuovo piano non esiste sul server finché non si preme "Salva".
const duplicaDaQuery = route.query.duplicaDa as string | undefined
const modalitaCreazione = computed(() => !pianoIdRoute)

const caricamento = ref(!modalitaCreazione.value || !!duplicaDaQuery)
const erroreCaricamento = ref<string | null>(null)
const nonTrovato = ref(false)

// --- Selezione paziente e modalità, prima ancora che il piano esista sul server:
// tutto (nome, modalità, pasti/target macro/esempi) resta locale finché non si preme
// "Salva", che crea il piano e vi applica subito il contenuto costruito in questa pagina. ---
const pazienteSelezionato = ref<Paziente | null>(null)
const modalitaScelta = ref<ModalitaPiano>('PASTI')
const modalitaTarget = ref<ModalitaPiano | null>(null)
const confermaCambioModalitaAperta = ref(false)

async function caricaPazienteQuery(id: string) {
  try {
    pazienteSelezionato.value = await dettaglioPaziente(id)
  } catch {
    // Nessun blocco: l'utente può comunque selezionare un paziente dal combobox.
  }
}

const piano = ref<PianoAlimentare | null>(null)
const nome = ref('Nuovo piano')
const obiettivoKcalInput = ref('')
const dataFineInput = ref('')
// Data di partenza: impostabile solo alla creazione (immutabile dopo, come modalità e paziente).
const dataInizioInput = ref(oggiIso())
// Dopo il salvataggio dataInizioInput non riflette più la data di partenza reale (resta quella
// digitata prima del salvataggio, il campo non è più editabile né aggiornato): per validare la
// data di fine contro la data di partenza vera va usata piano.dataInizio quando il piano esiste.
const dataInizioEffettiva = computed(() => piano.value?.dataInizio ?? dataInizioInput.value)

const errori = ref<Record<string, string>>({})
function pulisciErroreSeCorretto(chiave: string, valida: (valore: string) => string | undefined, valore: string) {
  if (errori.value[chiave] && !valida(valore)) {
    const nuovi = { ...errori.value }
    delete nuovi[chiave]
    errori.value = nuovi
  }
}
// Testo scritto nelle date che non è una data valida (bug 08 del collaudo): vedi DatePicker.
const dataInizioNonValida = ref(false)
const dataFineNonValida = ref(false)
function onDataInizioChange(valore: string) {
  dataInizioInput.value = valore
  pulisciErroreSeCorretto('dataInizio', (v) => erroreDataInizioPiano(v, dataInizioNonValida.value), valore)
}
watch(dataInizioNonValida, () => {
  pulisciErroreSeCorretto('dataInizio', (v) => erroreDataInizioPiano(v, dataInizioNonValida.value), dataInizioInput.value)
})
watch(dataFineNonValida, () => {
  pulisciErroreSeCorretto('dataFine', (v) => erroreDataFinePiano(v, dataInizioEffettiva.value, dataFineNonValida.value), dataFineInput.value)
})
function controllaDataInizio() {
  const errore = erroreDataInizioPiano(dataInizioInput.value, dataInizioNonValida.value)
  if (errore) errori.value = { ...errori.value, dataInizio: errore }
}
function controllaDataFine() {
  const errore = erroreDataFinePiano(dataFineInput.value, dataInizioEffettiva.value, dataFineNonValida.value)
  if (errore) errori.value = { ...errori.value, dataFine: errore }
}
// Vero quando l'utente ha digitato la data di fine: da lì in poi non viene più precompilata dalla prossima visita.
const dataFineModificataDallUtente = ref(false)
function onDataFineChange(valore: string) {
  dataFineModificataDallUtente.value = true
  dataFineInput.value = valore
  pulisciErroreSeCorretto('dataFine', (v) => erroreDataFinePiano(v, dataInizioEffettiva.value, dataFineNonValida.value), valore)
}
function onObiettivoKcalInput(valore: string | number) {
  const filtrato = filtraKcal(String(valore))
  obiettivoKcalInput.value = filtrato
  pulisciErroreSeCorretto('obiettivoKcal', erroreObiettivoKcal, filtrato)
}

// Un paziente scelto (o un piano già caricato) basta per mostrare il builder.
const pronto = computed(() => piano.value !== null || pazienteSelezionato.value !== null)
// Un piano nuovo, in bozza o attivo è modificabile (la modalità compresa); il backend risponde 409
// altrimenti. Per un piano concluso modalitaScelta resta quella caricata dal server (vedi applicaPiano).
const modalitaAttiva = computed(() => modalitaScelta.value)
const pazienteArchiviato = computed(() => piano.value?.pazienteArchiviato === true)
const modalitaModificabile = computed(() => !piano.value || (piano.value.stato !== 'CONCLUSO' && !pazienteArchiviato.value))
// Un piano concluso (scaduto o terminato), o di un paziente archiviato, è solo consultabile: nessun campo modificabile, niente "Salva".
const solaLettura = computed(() => !modalitaModificabile.value)
/** Un piano concluso si apre per leggerlo: i valori sembrano testo e non campi, a contrasto pieno e senza suggerimenti di compilazione. */
const classiSolaLettura = computed(() =>
  solaLettura.value
    ? '[&_input]:opacity-100! [&_textarea]:opacity-100! [&_input]:cursor-default! [&_textarea]:cursor-default! [&_input::placeholder]:text-transparent! [&_textarea::placeholder]:text-transparent! [&_input]:border-transparent! [&_input]:bg-transparent! [&_input]:px-0!'
    : '',
)

// Tre stati: "Concluso" raccoglie già lato API i piani scaduti (data di fine passata) e quelli terminati a mano.
type StatoPagina = StatoPiano
const statoPagina = computed<StatoPagina>(() => piano.value?.stato ?? 'BOZZA')
const BADGE_STATO: Record<StatoPagina, { etichetta: string; classi: string }> = {
  BOZZA: { etichetta: 'Bozza', classi: TONI_STATO.daFare },
  ATTIVO: { etichetta: 'Attivo', classi: TONI_STATO.attivo },
  CONCLUSO: { etichetta: 'Concluso', classi: TONI_STATO.neutro },
}

const testoRiquadroSolaLettura = computed(() => {
  if (piano.value?.stato !== 'CONCLUSO') return 'Paziente archiviato: ripristinalo per modificare il piano.'
  const fine = piano.value.dataFine
  const seguito = pazienteArchiviato.value ? 'Il paziente è archiviato: ripristinalo per duplicare il piano.' : 'Per proseguire, duplicalo come nuovo piano.'
  return `Piano concluso${fine ? ` il ${formattaDataItalianaConMese(fine)}` : ''}: contenuti e note sono consultabili in sola lettura. ${seguito}`
})

// Note di aggiornamento: si consultano su ogni piano non in bozza e si inseriscono solo con piano attivo.
const note = ref<NotaPiano[]>([])
const noteAperte = ref(false)
async function caricaNote(pianoId: string) {
  try {
    note.value = await noteDelPiano(pianoId)
  } catch {
    note.value = []
  }
}
// Si ricarica anche all'attivazione (la bozza non ha note, il piano appena attivato parte da zero).
watch(
  () => `${piano.value?.id}|${piano.value?.stato}`,
  () => {
    noteAperte.value = false
    const corrente = piano.value
    if (corrente && corrente.stato !== 'BOZZA') caricaNote(corrente.id)
    else note.value = []
  },
)
function onNotaAggiunta(nuova: NotaPiano) {
  note.value = [...note.value, nuova].sort((a, b) => b.data.localeCompare(a.data) || b.createdAt.localeCompare(a.createdAt))
}
function onNotaEliminata(notaId: string) {
  note.value = note.value.filter((n) => n.id !== notaId)
}
const idPazienteVisualizzato = computed(() => piano.value?.pazienteId ?? pazienteSelezionato.value?.id ?? null)
const nomePazienteVisualizzato = computed(() => {
  if (piano.value) return piano.value.pazienteNomeCompleto
  if (pazienteSelezionato.value) return `${pazienteSelezionato.value.nome} ${pazienteSelezionato.value.cognome}`
  return ''
})
// Iniziali come negli avatar delle liste (prima lettera di nome e di cognome).
const inizialiPazienteVisualizzato = computed(() => {
  if (piano.value) return inizialiPaziente(piano.value.pazienteNome, piano.value.pazienteCognome)
  if (pazienteSelezionato.value) return inizialiPaziente(pazienteSelezionato.value.nome, pazienteSelezionato.value.cognome)
  return ''
})

// pazienteIdQuery (presente solo aprendo questa pagina da "Nuovo piano" nella scheda paziente)
// ha sempre priorità: identifica da dove si è arrivati e resta valido anche dopo il primo
// salvataggio, quando router.replace porta l'URL da /piani-alimentari/nuovo?pazienteId=X a
// /piani-alimentari/:id (senza query) e piano.value diventa valorizzato — pazienteIdQuery,
// letto una sola volta al mount, non cambia con quella navigazione (stessa istanza componente).
// Senza pazienteIdQuery non si può assumere "/piani-alimentari" come unica origine possibile:
// questa pagina (sia /piani-alimentari/nuovo sia /piani-alimentari/:id) è raggiungibile anche
// dalla Command Palette (Ctrl+K, disponibile da qualunque pagina), quindi si preferisce
// router.back() (la vera pagina precedente) quando c'è cronologia, e solo in mancanza di
// cronologia si ripiega sulla lista piani. Stessa logica sia per il link in alto sia se in
// futuro servisse un pulsante "Annulla" equivalente a quello di VisitaFormView.
// Quando si andrà indietro con router.back() (nessun pazienteIdQuery ma c'è cronologia), la
// destinazione reale non è la lista piani ma la pagina chiamante: l'etichetta deve dirlo in modo
// generico ("Torna indietro"), altrimenti mentirebbe su dove porta il click.
const haCronologia = !!router.options.history.state.back
const linkIndietro = computed(() => (pazienteIdQuery ? `/pazienti/${pazienteIdQuery}` : '/piani-alimentari'))
const testoLinkIndietro = computed(() => {
  if (pazienteIdQuery) return 'Torna al paziente'
  return haCronologia ? 'Torna indietro' : 'Torna ai piani alimentari'
})

function tornaIndietro() {
  if (pazienteIdQuery) {
    router.push(`/pazienti/${pazienteIdQuery}`)
  } else if (router.options.history.state.back) {
    router.back()
  } else {
    router.push('/piani-alimentari')
  }
}

// Ultima visita del paziente scelto: guida il nome suggerito ("{Obiettivo} · fase {n}") e la
// stima TDEE prima che il piano esista sul server (vedi calcolaSuggerimentoTdee) quando si sta
// creando un piano nuovo; caricata anche per un piano già esistente (vedi caricaPiano) per
// mostrarla nel sottotitolo della pagina (vedi sottotitoloVisita) in entrambi i flussi.
// Presa da GET /pazienti/{id}/visite e non da Paziente.obiettivoUltimaVisita: quest'ultimo è
// valorizzato solo dall'endpoint di ricerca/lista pazienti, non da GET /pazienti/{id} (usato
// per precompilare il paziente quando si apre questa pagina da "Nuovo piano" nella scheda
// paziente) — usarlo lasciava il titolo bloccato su "Nuovo piano" in quel solo percorso.
const ultimaVisitaSelezionato = ref<Visita | null>(null)
async function caricaUltimaVisita(pazienteId: string): Promise<Visita | null> {
  try {
    const lista = await visite(pazienteId)
    return lista.length > 0 ? lista[lista.length - 1] : null
  } catch {
    return null
  }
}
// Vero quando la pagina è precompilata da un piano duplicato: il nome arriva dalla copia e non va
// sostituito da quello suggerito in base all'ultima visita.
const nomeDaCopia = ref(false)
watch(pazienteSelezionato, async (paziente) => {
  ultimaVisitaSelezionato.value = null
  if (!paziente || piano.value) return
  if (!dataFineModificataDallUtente.value) {
    // Data di fine suggerita = giorno della prossima visita, solo se successiva alla data di inizio
    // (confronto tra stringhe ISO YYYY-MM-DD, senza Date).
    const dataProssima = paziente.prossimaVisita ? paziente.prossimaVisita.slice(0, 10) : ''
    const eraPulitoDataFine = !modificato.value
    dataFineInput.value = dataProssima && dataProssima > dataInizioInput.value ? dataProssima : ''
    if (eraPulitoDataFine) fissaBase()
  }
  const ultimaVisita = await caricaUltimaVisita(paziente.id)
  ultimaVisitaSelezionato.value = ultimaVisita
  // Obiettivo precompilato con il valore suggerito, come fa il backend alla creazione della bozza.
  // Prima compariva solo come placeholder: il campo sembrava pieno ma era vuoto (barra Energia ferma
  // a 0% e "obbligatorio" al salvataggio). Non è una modifica dell'utente: la pagina resta "pulita".
  if (ultimaVisita && !obiettivoKcalInput.value) {
    const suggerito = calcolaSuggerimentoTdee(paziente, ultimaVisita)
    if (suggerito) {
      const eraPulitoObiettivo = !modificato.value
      obiettivoKcalInput.value = String(Math.round(suggerito.kcal))
      if (eraPulitoObiettivo) fissaBase()
    }
  }
  if (!ultimaVisita || nomeDaCopia.value) return

  const etichetta = ETICHETTE_OBIETTIVO[ultimaVisita.obiettivo]
  // Il nome suggerito non è una modifica dell'utente: se finora non era cambiato nulla, resta "pulito".
  const eraPulito = !modificato.value
  try {
    const pagina = await cercaPiani({ pazienteId: paziente.id, dimensione: 100 })
    const conteggio = pagina.contenuto.filter((p) => p.nome.startsWith(`${etichetta} · fase `)).length
    nome.value = `${etichetta} · fase ${conteggio + 1}`
  } catch {
    nome.value = `${etichetta} · fase 1`
  }
  if (eraPulito) fissaBase()
})

const sottotitoloVisita = computed(() => {
  const visita = ultimaVisitaSelezionato.value
  if (!visita) return null
  return `Ultima visita: ${ETICHETTE_OBIETTIVO[visita.obiettivo]} ${conArticolo('del', formattaDataItalianaConMese(visita.dataVisita))}`
})

// Il tipo di piano si indica nel sottotitolo solo quando non è modificabile: con il selettore
// visibile (piano nuovo o in bozza) sarebbe una ripetizione.
const sottotitolo = computed(() =>
  [sottotitoloVisita.value, modalitaModificabile.value ? null : ETICHETTA_MODALITA[modalitaAttiva.value]]
    .filter(Boolean)
    .join(' · '),
)

const suggerimentoObiettivo = computed(() => {
  if (piano.value) {
    if (piano.value.obiettivoKcalSuggerito === null || piano.value.formulaBmrUsata === null) return null
    return {
      kcal: piano.value.obiettivoKcalSuggerito,
      formula: piano.value.formulaBmrUsata,
      sottoSoglia: piano.value.sottoSogliaSicurezza,
    }
  }
  if (!pazienteSelezionato.value || !ultimaVisitaSelezionato.value) return null
  return calcolaSuggerimentoTdee(pazienteSelezionato.value, ultimaVisitaSelezionato.value)
})

/** Da dove vengono le kcal proposte, scritto sotto il campo; il numero solo se nel campo ce n'è un altro. */
const notaObiettivoKcal = computed(() => {
  const suggerimento = suggerimentoObiettivo.value
  if (suggerimento) {
    const kcal = String(Math.round(suggerimento.kcal))
    const origine = ORIGINE_TDEE[suggerimento.formula]
    const testo = obiettivoKcalInput.value === kcal ? `Calcolate ${origine}.` : `Suggerite ${kcal}, ${origine}.`
    return suggerimento.sottoSoglia ? `${testo} È sotto la soglia minima indicativa.` : testo
  }
  if (!piano.value && !pazienteSelezionato.value) return ''
  if (!piano.value && !ultimaVisitaSelezionato.value) return 'Nessuna visita registrata: scrivile a mano.'
  return 'Nessun suggerimento per questo obiettivo: scrivile a mano.'
})

interface RigaLocale {
  clientId: string
  alimentoId: string | null
  nome: string
  kcal100g: number
  proteine100g: number
  carboidrati100g: number
  grassi100g: number
  zuccheri100g: number | null
  fibre100g: number | null
  ferro100mg: number | null
  calcio100mg: number | null
  acqua100g: number | null
  grammi: number
}

interface PastoLocale {
  clientId: string
  giornoSettimana: GiornoSettimana
  nome: string
  tipo: TipoPasto
  nota: string | null
  righe: RigaLocale[]
}

const pastiLocali = ref<PastoLocale[]>([])

interface GiornoMacroLocale {
  giornoSettimana: GiornoSettimana
  kcalTarget: string
  proteineTarget: string
  carboidratiTarget: string
  grassiTarget: string
  nota: string | null
}
const giorniMacroLocali = ref<GiornoMacroLocale[]>([])

const GIORNI: { chiave: GiornoSettimana; etichetta: string }[] = [
  { chiave: 'LUNEDI', etichetta: 'Lunedì' },
  { chiave: 'MARTEDI', etichetta: 'Martedì' },
  { chiave: 'MERCOLEDI', etichetta: 'Mercoledì' },
  { chiave: 'GIOVEDI', etichetta: 'Giovedì' },
  { chiave: 'VENERDI', etichetta: 'Venerdì' },
  { chiave: 'SABATO', etichetta: 'Sabato' },
  { chiave: 'DOMENICA', etichetta: 'Domenica' },
]
const giornoSelezionato = ref<GiornoSettimana>('LUNEDI')
const etichettaGiorno = computed(() => GIORNI.find((g) => g.chiave === giornoSelezionato.value)!.etichetta)
// Sul telefono i totali del giorno stanno nel pannello della settimana: quando esce dallo schermo compare la riga sottile.
const pannelloSettimana = ref<HTMLElement | null>(null)
const pannelloFuoriVista = ref(false)
useIntersectionObserver(pannelloSettimana, ([voce]) => { pannelloFuoriVista.value = !voce.isIntersecting })
/** Dal lunedì alla domenica e viceversa si gira in tondo. */
function spostaGiorno(passo: 1 | -1) {
  const indice = GIORNI.findIndex((g) => g.chiave === giornoSelezionato.value)
  giornoSelezionato.value = GIORNI[(indice + passo + GIORNI.length) % GIORNI.length].chiave
}

const PASTI_STANDARD: { tipo: TipoPasto; nome: string }[] = [
  { tipo: 'COLAZIONE', nome: 'Colazione' },
  { tipo: 'SPUNTINO_MATTINA', nome: 'Spuntino mattina' },
  { tipo: 'PRANZO', nome: 'Pranzo' },
  { tipo: 'SPUNTINO_POMERIGGIO', nome: 'Spuntino pomeriggio' },
  { tipo: 'CENA', nome: 'Cena' },
]

// Prima del primo salvataggio non esiste ancora un piano da cui leggere pasti/target/esempi:
// si parte con la stessa struttura template che PianoAlimentareService.creaBozza() genera lato
// server per una bozza appena creata (7 giorni × 5 pasti standard, 7 righe macro vuote, 5
// esempi standard) — altrimenti il primo salvataggio, sostituendo integralmente la struttura
// col contenuto (vuoto) di questa pagina, cancellerebbe il template che il server crea da solo.
// Stessi template usati per resettare la sezione abbandonata a un cambio modalità (vedi
// resettaSezione), cosí i dati scartati non riappaiono se si torna sulla stessa modalità.
function pastiTemplate(): PastoLocale[] {
  return GIORNI.flatMap((g) =>
    PASTI_STANDARD.map((p) => ({
      clientId: crypto.randomUUID(), giornoSettimana: g.chiave, nome: p.nome, tipo: p.tipo, nota: null, righe: [],
    })),
  )
}
function giorniMacroTemplate(): GiornoMacroLocale[] {
  return GIORNI.map((g) => ({
    giornoSettimana: g.chiave, kcalTarget: '', proteineTarget: '', carboidratiTarget: '', grassiTarget: '', nota: null,
  }))
}

pastiLocali.value = pastiTemplate()
giorniMacroLocali.value = giorniMacroTemplate()

function applicaGiorniMacroDaRisultato(risultato: PianoAlimentare) {
  giorniMacroLocali.value = GIORNI.map((g) => {
    const esistente = risultato.giorniMacroTarget.find((t) => t.giornoSettimana === g.chiave)
    return {
      giornoSettimana: g.chiave,
      kcalTarget: kcalPerCampo(esistente?.kcalTarget),
      proteineTarget: esistente?.proteineTarget != null ? String(esistente.proteineTarget).replace('.', ',') : '',
      carboidratiTarget: esistente?.carboidratiTarget != null ? String(esistente.carboidratiTarget).replace('.', ',') : '',
      grassiTarget: esistente?.grassiTarget != null ? String(esistente.grassiTarget).replace('.', ',') : '',
      nota: esistente?.nota ?? null,
    }
  })
}

interface EsempioLocale {
  clientId: string
  tipoPasto: TipoPasto
  nome: string
  nota: string | null
  righe: RigaLocale[]
}
const esempiLocali = ref<EsempioLocale[]>([])

const CATEGORIE_ESEMPI: { tipo: TipoPasto; etichetta: string }[] = [
  { tipo: 'COLAZIONE', etichetta: 'Colazione' },
  { tipo: 'SPUNTINO_MATTINA', etichetta: 'Spuntino mattina' },
  { tipo: 'PRANZO', etichetta: 'Pranzo' },
  { tipo: 'SPUNTINO_POMERIGGIO', etichetta: 'Spuntino pomeriggio' },
  { tipo: 'CENA', etichetta: 'Cena' },
]

// Stesso motivo del template dei pasti: un esempio "segnaposto" per categoria, come genera
// PianoAlimentareService.creaBozza() per una bozza ESEMPI appena creata.
function esempiTemplate(): EsempioLocale[] {
  return CATEGORIE_ESEMPI.map((c) => ({
    // "Esempio 1" e non il nome della categoria: dentro la sezione "Colazione" un esempio chiamato
    // "Colazione" ripeteva il titolo e non distingueva un esempio dall'altro.
    clientId: crypto.randomUUID(), tipoPasto: c.tipo, nome: 'Esempio 1', nota: null, righe: [],
  }))
}
esempiLocali.value = esempiTemplate()

// Prima del salvataggio, cambiare modalità sostituisce la sezione visibile: i dati già
// inseriti nella sezione lasciata non vengono mai inviati al server (solo la modalità scelta
// al momento del salvataggio ha una struttura persistita, vedi salva()), quindi vanno persi.
// La conferma del cambio (confermaCambioModalita) resetta la sezione lasciata al template
// vuoto, cosí tornare sulla stessa modalità in seguito non fa riapparire i dati scartati.
// "Valorizzata" = contiene qualcosa oltre il template vuoto di default.
function sezioneValorizzata(modalita: ModalitaPiano): boolean {
  if (modalita === 'PASTI') {
    return pastiLocali.value.some((p) => p.righe.length > 0) || pastiLocali.value.length > PASTI_STANDARD.length * GIORNI.length
  }
  if (modalita === 'MACRO') {
    return giorniMacroLocali.value.some((g) => g.kcalTarget || g.proteineTarget || g.carboidratiTarget || g.grassiTarget || g.nota)
  }
  return esempiLocali.value.some((e) => e.righe.length > 0 || e.nota) || esempiLocali.value.length > CATEGORIE_ESEMPI.length
}

/** Un piano caricato dal server ha popolata solo la sezione della sua modalità: l'altra parte dal template. */
function preparaSezione(modalita: ModalitaPiano) {
  if (modalita === 'PASTI' && pastiLocali.value.length === 0) pastiLocali.value = pastiTemplate()
  else if (modalita === 'MACRO' && giorniMacroLocali.value.length === 0) giorniMacroLocali.value = giorniMacroTemplate()
  else if (modalita === 'ESEMPI' && esempiLocali.value.length === 0) esempiLocali.value = esempiTemplate()
}

function selezionaModalita(opzione: ModalitaPiano) {
  if (!modalitaModificabile.value) return
  if (opzione === modalitaScelta.value) return
  if (sezioneValorizzata(modalitaScelta.value)) {
    modalitaTarget.value = opzione
    confermaCambioModalitaAperta.value = true
    return
  }
  preparaSezione(opzione)
  modalitaScelta.value = opzione
}

function confermaCambioModalita() {
  if (modalitaTarget.value) {
    if (modalitaScelta.value === 'PASTI') pastiLocali.value = pastiTemplate()
    else if (modalitaScelta.value === 'MACRO') giorniMacroLocali.value = giorniMacroTemplate()
    else esempiLocali.value = esempiTemplate()
    preparaSezione(modalitaTarget.value)
    modalitaScelta.value = modalitaTarget.value
  }
  modalitaTarget.value = null
  confermaCambioModalitaAperta.value = false
}

function annullaCambioModalita() {
  modalitaTarget.value = null
}

function esempiPerCategoria(tipo: TipoPasto) {
  return esempiLocali.value.filter((e) => e.tipoPasto === tipo)
}

function aggiungiEsempio(tipo: TipoPasto) {
  const numero = esempiPerCategoria(tipo).length + 1
  esempiLocali.value.push({ clientId: crypto.randomUUID(), tipoPasto: tipo, nome: `Esempio ${numero}`, nota: null, righe: [] })
}

/** Totali di un esempio: servono a confrontare a colpo d'occhio esempi intercambiabili tra loro. */
function totaliEsempio(esempio: EsempioLocale) {
  return esempio.righe.reduce(
    (t, r) => {
      const m = macroRiga(r)
      return { kcal: t.kcal + m.kcal, proteine: t.proteine + m.proteine, carboidrati: t.carboidrati + m.carboidrati, grassi: t.grassi + m.grassi }
    },
    { kcal: 0, proteine: 0, carboidrati: 0, grassi: 0 },
  )
}
function rimuoviEsempio(clientId: string) {
  esempiLocali.value = esempiLocali.value.filter((e) => e.clientId !== clientId)
}
function rimuoviRigaEsempio(esempioClientId: string, rigaClientId: string) {
  const esempio = esempiLocali.value.find((e) => e.clientId === esempioClientId)
  if (!esempio) return
  esempio.righe = esempio.righe.filter((r) => r.clientId !== rigaClientId)
}

function applicaEsempiDaRisultato(risultato: PianoAlimentare) {
  esempiLocali.value = risultato.esempi.map((e) => ({
    clientId: e.id,
    tipoPasto: e.tipoPasto,
    nome: e.nome,
    nota: e.nota,
    righe: e.righe.map((r) => ({ clientId: r.id, ...r })),
  }))
}

function applicaPiano(risultato: PianoAlimentare) {
  piano.value = risultato
  applicaContenuto(risultato)
  fissaBase()
}

// Modifiche non salvate: stato corrente dei campi confrontato con quello dell'ultimo caricamento/salvataggio.
// La data di partenza conta solo prima del primo salvataggio (dopo non è più modificabile).
function firma(dataInizio: string | null, contenuto: unknown[]) {
  const [modalita, nomePiano, kcal, dataFine, ...resto] = contenuto
  return JSON.stringify([modalita, nomePiano, kcal, dataFine, dataInizio, ...resto])
}
/** Tutto quello che "Salva" invia, tranne la data di partenza (che dopo il primo salvataggio non cambia più). */
function contenutoLocale(): unknown[] {
  return [
    modalitaScelta.value, nome.value, obiettivoKcalInput.value, dataFineInput.value,
    pastiLocali.value, giorniMacroLocali.value, esempiLocali.value,
  ]
}
const firmaCorrente = computed(() => firma(piano.value ? null : dataInizioInput.value, contenutoLocale()))
const firmaBase = ref<string | null>(null)
const modificato = computed(() => firmaBase.value !== null && firmaCorrente.value !== firmaBase.value)
function fissaBase() {
  firmaBase.value = firmaCorrente.value
}

// "Uscire senza salvare?" su ogni uscita dalla pagina, sidebar compresa (bug 13 del collaudo).
const {
  aperta: confermaAnnullaAperta,
  chiedi: chiediUscita,
  esciSenzaSalvare,
  consentiUscita,
} = useConfermaUscita(() => modificato.value)
/** "Annulla": esce subito se non ci sono modifiche, altrimenti chiede conferma. */
function annulla() {
  chiediUscita(tornaIndietro)
}

/** Riempie i campi locali dal piano dato, senza considerarlo il piano aperto (usato anche per le copie). */
function applicaContenuto(risultato: PianoAlimentare) {
  modalitaScelta.value = risultato.modalita
  nome.value = risultato.nome
  obiettivoKcalInput.value = kcalPerCampo(risultato.obiettivoKcal)
  dataFineInput.value = risultato.dataFine ?? ''
  pastiLocali.value = risultato.pasti.map((p) => ({
    clientId: p.id,
    giornoSettimana: p.giornoSettimana,
    nome: p.nome,
    tipo: p.tipo,
    nota: p.nota,
    righe: p.righe.map((r) => ({ clientId: r.id, ...r })),
  }))
  applicaGiorniMacroDaRisultato(risultato)
  applicaEsempiDaRisultato(risultato)
}

async function caricaPiano(id: string) {
  caricamento.value = true
  erroreCaricamento.value = null
  try {
    const risultato = await dettaglio(id)
    applicaPiano(risultato)
    // Non bloccante: il sottotitolo si popola appena disponibile, senza ritardare il resto
    // della pagina (stesso motivo per cui il watch su pazienteSelezionato non è mai atteso).
    caricaUltimaVisita(risultato.pazienteId).then((visita) => {
      ultimaVisitaSelezionato.value = visita
    })
  } catch (e) {
    nonTrovato.value = e instanceof ApiError && e.status === 404
    erroreCaricamento.value = nonTrovato.value ? 'Piano non trovato.' : 'Non è stato possibile caricare il piano.'
  } finally {
    caricamento.value = false
  }
}

const SUFFISSO_COPIA = ' (copia)'
const NOME_PIANO_MAX = 200 // stesso limite del backend
const NOME_CON_FASE = /^(.*\bfase\s+)(\d+)\s*$/i

/** "Ipertrofia · fase 2" → "Ipertrofia · fase 3"; senza "fase N" nel nome si aggiunge " (copia)". */
function nomeDellaCopia(nomeOrigine: string): string {
  const fase = NOME_CON_FASE.exec(nomeOrigine)
  if (fase) return `${fase[1]}${Number(fase[2]) + 1}`.slice(0, NOME_PIANO_MAX)
  return nomeOrigine.length + SUFFISSO_COPIA.length > NOME_PIANO_MAX
    ? nomeOrigine.slice(0, NOME_PIANO_MAX - SUFFISSO_COPIA.length) + SUFFISSO_COPIA
    : nomeOrigine + SUFFISSO_COPIA
}

/**
 * Precompila la pagina come "Nuovo piano" con il contenuto di un piano esistente: stessa modalità, struttura
 * e kcal, senza note, nome con la fase incrementata (vedi nomeDellaCopia), data di inizio oggi, nessuna data di fine.
 * Nulla viene creato sul server.
 */
async function caricaCopia(idOrigine: string) {
  caricamento.value = true
  erroreCaricamento.value = null
  try {
    const origine = await dettaglio(idOrigine)
    const paziente = await dettaglioPaziente(origine.pazienteId)
    piano.value = null
    errori.value = {}
    nomeDaCopia.value = true
    applicaContenuto(origine)
    nome.value = nomeDellaCopia(origine.nome)
    dataFineInput.value = ''
    dataInizioInput.value = oggiIso()
    pazienteSelezionato.value = paziente
    fissaBase()
  } catch (e) {
    nonTrovato.value = e instanceof ApiError && e.status === 404
    erroreCaricamento.value = nonTrovato.value ? 'Piano da duplicare non trovato.' : 'Non è stato possibile caricare il piano da duplicare.'
  } finally {
    caricamento.value = false
  }
}

function caricaPagina() {
  if (duplicaDaQuery) caricaCopia(duplicaDaQuery)
  else if (pianoIdRoute) caricaPiano(pianoIdRoute)
}

onMounted(() => {
  if (duplicaDaQuery || pianoIdRoute) {
    caricaPagina()
  } else {
    if (pazienteIdQuery) caricaPazienteQuery(pazienteIdQuery)
    fissaBase()
  }
})

const pastiDelGiorno = computed(() =>
  pastiLocali.value.filter((p) => p.giornoSettimana === giornoSelezionato.value),
)

const macroDelGiornoSelezionato = computed(() =>
  giorniMacroLocali.value.find((g) => g.giornoSettimana === giornoSelezionato.value),
)

// Kcal che risultano dai macro inseriti (4/4/9 kcal per grammo), per accorgersi se non tornano con
// le kcal del giorno: "incoerente" oltre il 5% di scarto. Null finché non c'è almeno un macro.
const coerenzaMacroGiorno = computed(() => {
  const g = macroDelGiornoSelezionato.value
  if (!g) return null
  const p = numeroItalianoOpzionale(g.proteineTarget) ?? 0
  const c = numeroItalianoOpzionale(g.carboidratiTarget) ?? 0
  const gr = numeroItalianoOpzionale(g.grassiTarget) ?? 0
  if (!p && !c && !gr) return null
  const daMacro = Math.round(p * 4 + c * 4 + gr * 9)
  const kcal = numeroItalianoOpzionale(g.kcalTarget)
  const incoerente = !!kcal && Math.abs(daMacro - kcal) / kcal > 0.05
  return { daMacro, incoerente }
})

const confermaMacroAperta = ref(false)
/** Come «Copia negli altri giorni»: si chiede solo se si sostituisce qualcosa di diverso. */
function chiediMacroATuttiIGiorni() {
  const corrente = macroDelGiornoSelezionato.value
  if (!corrente) return
  const valori = (g: GiornoMacroLocale) => [g.kcalTarget, g.proteineTarget, g.carboidratiTarget, g.grassiTarget, g.nota ?? '']
  const sovrascrive = giorniMacroLocali.value.some((g) => valori(g).some(Boolean) && valori(g).join('|') !== valori(corrente).join('|'))
  if (sovrascrive) confermaMacroAperta.value = true
  else applicaMacroATuttiIGiorni()
}
function applicaMacroATuttiIGiorni() {
  const corrente = macroDelGiornoSelezionato.value
  if (!corrente) return
  giorniMacroLocali.value = giorniMacroLocali.value.map((g) => ({ ...corrente, giornoSettimana: g.giornoSettimana }))
}

function macroRiga(riga: RigaLocale) {
  const rapporto = riga.grammi / 100
  return {
    kcal: riga.kcal100g * rapporto,
    proteine: riga.proteine100g * rapporto,
    carboidrati: riga.carboidrati100g * rapporto,
    grassi: riga.grassi100g * rapporto,
    zuccheri: (riga.zuccheri100g ?? 0) * rapporto,
    fibre: (riga.fibre100g ?? 0) * rapporto,
    ferro: (riga.ferro100mg ?? 0) * rapporto,
    calcio: (riga.calcio100mg ?? 0) * rapporto,
    acqua: (riga.acqua100g ?? 0) * rapporto,
  }
}
function kcalPasto(pasto: PastoLocale) {
  return Math.round(pasto.righe.reduce((somma, r) => somma + macroRiga(r).kcal, 0))
}
function totaliGiorno(giorno: GiornoSettimana) {
  const righe = pastiLocali.value.filter((p) => p.giornoSettimana === giorno).flatMap((p) => p.righe)
  return righe.reduce(
    (somma, r) => {
      const m = macroRiga(r)
      return {
        kcal: somma.kcal + m.kcal,
        proteine: somma.proteine + m.proteine,
        carboidrati: somma.carboidrati + m.carboidrati,
        grassi: somma.grassi + m.grassi,
        zuccheri: somma.zuccheri + m.zuccheri,
        fibre: somma.fibre + m.fibre,
        ferro: somma.ferro + m.ferro,
        calcio: somma.calcio + m.calcio,
        acqua: somma.acqua + m.acqua,
      }
    },
    { kcal: 0, proteine: 0, carboidrati: 0, grassi: 0, zuccheri: 0, fibre: 0, ferro: 0, calcio: 0, acqua: 0 },
  )
}
const totaliGiornoSelezionato = computed(() => totaliGiorno(giornoSelezionato.value))

const obiettivoKcalNumero = computed(() => numeroItalianoOpzionale(obiettivoKcalInput.value) ?? 0)

/** I sette giorni del grafico: la somma dei pasti o, in «Macronutrienti», i target digitati (lì i pasti non esistono). */
const settimana = computed<GiornoDelPiano[]>(() =>
  GIORNI.map((g) => {
    if (modalitaAttiva.value !== 'MACRO') return { ...g, ...totaliGiorno(g.chiave) }
    const target = giorniMacroLocali.value.find((m) => m.giornoSettimana === g.chiave)
    const numero = (valore?: string) => numeroItalianoOpzionale(valore ?? '') || 0
    const [proteine, carboidrati, grassi] = [target?.proteineTarget, target?.carboidratiTarget, target?.grassiTarget].map(numero) as [number, number, number]
    // Senza kcal scritte valgono quelle dei macro: con i grammi compilati il giorno non è vuoto.
    return { ...g, kcal: numero(target?.kcalTarget) || proteine * 4 + carboidrati * 4 + grassi * 9, proteine, carboidrati, grassi }
  }),
)

function percentuale(valore: number, target: number) {
  return target > 0 ? Math.min(100, Math.round((valore / target) * 100)) : 0
}

// Ripartizione indicativa 25% proteine / 50% carboidrati / 25% grassi sull'obiettivo
// giornaliero, solo per dimensionare le barre di avanzamento delle macro card.
const macroCardsGiorno = computed(() => {
  const obiettivo = obiettivoKcalNumero.value
  const t = totaliGiornoSelezionato.value
  const targetProteine = (obiettivo * 0.25) / 4
  const targetCarboidrati = (obiettivo * 0.5) / 4
  const targetGrassi = (obiettivo * 0.25) / 9
  return [
    // Proteine, carboidrati e grassi hanno gli stessi colori delle barre della settimana.
    { label: 'Energia', principale: true, val: Math.round(t.kcal), unit: 'kcal', target: obiettivo, pct: percentuale(t.kcal, obiettivo), colore: 'var(--fg2)' },
    { label: 'Proteine', principale: false, val: Math.round(t.proteine), unit: 'g', target: targetProteine, pct: percentuale(t.proteine, targetProteine), colore: 'var(--chart-1)' },
    { label: 'Carboidrati', principale: false, val: Math.round(t.carboidrati), unit: 'g', target: targetCarboidrati, pct: percentuale(t.carboidrati, targetCarboidrati), colore: 'var(--chart-3)' },
    { label: 'Grassi', principale: false, val: Math.round(t.grassi), unit: 'g', target: targetGrassi, pct: percentuale(t.grassi, targetGrassi), colore: 'var(--chart-2)' },
  ]
})

const macroCardsPiccole = computed(() => {
  const t = totaliGiornoSelezionato.value
  return [
    { label: 'Zuccheri', val: Math.round(t.zuccheri), unit: 'g' },
    { label: 'Fibra', val: Math.round(t.fibre), unit: 'g' },
    { label: 'Ferro', val: Math.round(t.ferro), unit: 'mg' },
    { label: 'Calcio', val: Math.round(t.calcio), unit: 'mg' },
    { label: 'Acqua', val: Math.round(t.acqua), unit: 'g' },
  ]
})

function aggiungiPasto() {
  pastiLocali.value.push({
    clientId: crypto.randomUUID(),
    giornoSettimana: giornoSelezionato.value,
    nome: 'Pasto extra',
    tipo: 'ALTRO',
    nota: null,
    righe: [],
  })
}
function rimuoviPasto(clientId: string) {
  pastiLocali.value = pastiLocali.value.filter((p) => p.clientId !== clientId)
}

function copiaRighe(righe: RigaLocale[]): RigaLocale[] {
  return righe.map((r) => ({ ...r, clientId: crypto.randomUUID() }))
}

/** Copia del pasto nello stesso giorno, subito dopo l'originale. */
function duplicaPasto(clientId: string) {
  const indice = pastiLocali.value.findIndex((p) => p.clientId === clientId)
  if (indice < 0) return
  const originale = pastiLocali.value[indice]
  pastiLocali.value.splice(indice + 1, 0, {
    ...originale, clientId: crypto.randomUUID(), nome: `${originale.nome} (copia)`, righe: copiaRighe(originale.righe),
  })
}

// "Copia negli altri giorni": negli altri sei giorni il pasto corrispondente (stesso tipo; per i
// pasti extra, stesso nome) prende gli alimenti e la nota di questo; se manca, viene aggiunto.
// Se in qualche giorno quel pasto ha già alimenti si chiede conferma, perché verrebbero sostituiti.
function pastoCorrispondente(origine: PastoLocale, giorno: GiornoSettimana) {
  return pastiLocali.value.find((p) =>
    p.giornoSettimana === giorno && (origine.tipo === 'ALTRO' ? p.nome === origine.nome : p.tipo === origine.tipo),
  )
}
const copiaPendente = ref<string | null>(null)
function chiediCopiaNegliAltriGiorni(clientId: string) {
  const origine = pastiLocali.value.find((p) => p.clientId === clientId)
  if (!origine) return
  const sovrascrive = GIORNI.some((g) =>
    g.chiave !== origine.giornoSettimana && (pastoCorrispondente(origine, g.chiave)?.righe.length ?? 0) > 0,
  )
  if (sovrascrive) copiaPendente.value = clientId
  else copiaNegliAltriGiorni(clientId)
}
function copiaNegliAltriGiorni(clientId: string) {
  copiaPendente.value = null
  const origine = pastiLocali.value.find((p) => p.clientId === clientId)
  if (!origine) return
  for (const g of GIORNI) {
    if (g.chiave === origine.giornoSettimana) continue
    const destinazione = pastoCorrispondente(origine, g.chiave)
    if (destinazione) {
      destinazione.righe = copiaRighe(origine.righe)
      destinazione.nota = origine.nota
    } else {
      pastiLocali.value.push({ ...origine, clientId: crypto.randomUUID(), giornoSettimana: g.chiave, righe: copiaRighe(origine.righe) })
    }
  }
  toast.success(`Copiato negli altri giorni: ${origine.nome}.`)
}

// Rimuovere un pasto/esempio con alimenti già inseriti richiede conferma (si perderebbero
// senza preavviso); uno vuoto si rimuove subito, non c'è nulla da perdere.
const rimozionePendente = ref<{ tipo: 'pasto' | 'esempio'; clientId: string } | null>(null)

function chiediRimuoviPasto(clientId: string) {
  const pasto = pastiLocali.value.find((p) => p.clientId === clientId)
  if (pasto && pasto.righe.length > 0) {
    rimozionePendente.value = { tipo: 'pasto', clientId }
  } else {
    rimuoviPasto(clientId)
  }
}

function chiediRimuoviEsempio(clientId: string) {
  const esempio = esempiLocali.value.find((e) => e.clientId === clientId)
  if (esempio && esempio.righe.length > 0) {
    rimozionePendente.value = { tipo: 'esempio', clientId }
  } else {
    rimuoviEsempio(clientId)
  }
}

function confermaRimozione() {
  if (!rimozionePendente.value) return
  if (rimozionePendente.value.tipo === 'pasto') rimuoviPasto(rimozionePendente.value.clientId)
  else rimuoviEsempio(rimozionePendente.value.clientId)
  rimozionePendente.value = null
}

const addModalAperto = ref(false)
const pastoTargetClientId = ref<string | null>(null)
// L'"apertura" del modal aggiungi-alimento ora deve sapere se il bersaglio è un pasto o un esempio.
const esempioTargetClientId = ref<string | null>(null)

function apriAggiungiAlimento(pastoClientId: string) {
  esempioTargetClientId.value = null
  pastoTargetClientId.value = pastoClientId
  addModalAperto.value = true
}
function apriAggiungiAlimentoEsempio(esempioClientId: string) {
  pastoTargetClientId.value = null
  esempioTargetClientId.value = esempioClientId
  addModalAperto.value = true
}
function onAlimentoAggiunto(riga: Omit<RigaLocale, 'clientId'>) {
  if (esempioTargetClientId.value) {
    const esempio = esempiLocali.value.find((e) => e.clientId === esempioTargetClientId.value)
    esempio?.righe.push({ clientId: crypto.randomUUID(), ...riga })
    return
  }
  const pasto = pastiLocali.value.find((p) => p.clientId === pastoTargetClientId.value)
  pasto?.righe.push({ clientId: crypto.randomUUID(), ...riga })
}
function rimuoviRiga(pastoClientId: string, rigaClientId: string) {
  const pasto = pastiLocali.value.find((p) => p.clientId === pastoClientId)
  if (!pasto) return
  pasto.righe = pasto.righe.filter((r) => r.clientId !== rigaClientId)
}

// Sostituzione di un alimento: la riga può stare in un pasto o in un esempio, secondo la modalità.
const sostituzioneAperta = ref(false)
const rigaInSostituzione = ref<string | null>(null)
const righeDelPiano = computed<RigaLocale[]>(() =>
  (modalitaAttiva.value === 'ESEMPI' ? esempiLocali.value : pastiLocali.value).flatMap((contenitore) => contenitore.righe),
)

function apriSostituisci(rigaClientId: string) {
  // La riga va impostata prima di aprire: il dialog legge `riga` nel momento in cui si apre.
  rigaInSostituzione.value = rigaClientId
  sostituzioneAperta.value = true
}
const rigaDaSostituire = computed(() => righeDelPiano.value.find((r) => r.clientId === rigaInSostituzione.value))
// Le altre righe con lo stesso alimento, in tutti i giorni (o in tutti gli esempi) del piano.
const altreRigheUguali = computed<RigaLocale[]>(() => {
  const base = rigaDaSostituire.value
  if (!base) return []
  return righeDelPiano.value.filter((r) => r !== base && stessoAlimento(r, base))
})
function onSostituito(sostituto: DatiAlimentoRiga, mantenuto: ValoreMantenuto, ancheAltreRighe: boolean) {
  const base = rigaDaSostituire.value
  if (!base) return
  // Si raccolgono le righe bersaglio prima di modificarne una: dopo la sostituzione la riga di partenza non coincide più.
  const bersagli = ancheAltreRighe ? [base, ...altreRigheUguali.value] : [base]
  const nuoviErrori = { ...erroriGrammi.value }
  const nuoviInput = { ...grammiInputPerRiga.value }
  for (const riga of bersagli) {
    if (!applicaSostituzione(riga, sostituto, mantenuto)) continue
    // I grammi sono stati ricalcolati: il testo digitato e gli errori della riga non valgono più.
    delete nuoviInput[riga.clientId]
    delete nuoviErrori[riga.clientId]
    grammiNegativi.delete(riga.clientId)
  }
  grammiInputPerRiga.value = nuoviInput
  erroriGrammi.value = nuoviErrori
}
// Buffer di visualizzazione per il campo grammi: tenere il valore digitato come stringa
// (con virgola) finché l'utente scrive, invece di rimbalzare sul numero parsato a ogni
// tasto — altrimenti non si riesce mai a digitare la virgola decimale (es. "62,5").
const grammiInputPerRiga = ref<Record<string, string>>({})
// Errori dei grammi per riga (clientId → messaggio). Un meno incollato resta visibile e blocca il
// salvataggio invece di sparire (bug 06); una porzione da 0 g non si salva (bug 07).
const erroriGrammi = ref<Record<string, string>>({})
const grammiNegativi = new Set<string>()

function grammiVisualizzati(riga: RigaLocale) {
  return grammiInputPerRiga.value[riga.clientId] ?? String(riga.grammi).replace('.', ',')
}
function erroreGrammiRiga(riga: RigaLocale): string | undefined {
  return erroreGrammiPorzione(grammiVisualizzati(riga).replace(/^-/, ''), grammiNegativi.has(riga.clientId))
}
function aggiornaGrammi(riga: RigaLocale | undefined, rigaClientId: string, valore: string | number) {
  const grezzo = String(valore)
  const negativo = grezzo.includes('-')
  const filtrato = filtraDecimaleItaliano(grezzo)
  grammiInputPerRiga.value[rigaClientId] = negativo ? `-${filtrato}` : filtrato
  if (negativo) grammiNegativi.add(rigaClientId)
  else grammiNegativi.delete(rigaClientId)
  if (!riga) return
  const numero = numeroItalianoOpzionale(filtrato)
  if (!negativo && numero !== undefined && Number.isFinite(numero)) riga.grammi = numero
  // Il meno si segnala subito; gli altri errori compaiono al salvataggio e spariscono appena corretti.
  const errore = erroreGrammiRiga(riga)
  const nuovi = { ...erroriGrammi.value }
  if (errore && (negativo || nuovi[rigaClientId])) nuovi[rigaClientId] = errore
  else if (!errore) delete nuovi[rigaClientId]
  erroriGrammi.value = nuovi
}
function onGrammiInput(pastoClientId: string, rigaClientId: string, valore: string | number) {
  const pasto = pastiLocali.value.find((p) => p.clientId === pastoClientId)
  aggiornaGrammi(pasto?.righe.find((r) => r.clientId === rigaClientId), rigaClientId, valore)
}
function onGrammiInputEsempio(esempioClientId: string, rigaClientId: string, valore: string | number) {
  const esempio = esempiLocali.value.find((e) => e.clientId === esempioClientId)
  aggiornaGrammi(esempio?.righe.find((r) => r.clientId === rigaClientId), rigaClientId, valore)
}
/**
 * Controlla i grammi di tutte le righe della modalità attiva. Le righe dei pasti stanno in sette giorni e se
 * ne vede uno alla volta: se l'errore è in un altro giorno si passa a quel giorno, così l'errore è in vista.
 */
function validaGrammi(): boolean {
  const nuovi: Record<string, string> = {}
  let primoGiorno: GiornoSettimana | null = null
  if (modalitaAttiva.value === 'PASTI') {
    for (const pasto of pastiLocali.value) {
      for (const riga of pasto.righe) {
        const errore = erroreGrammiRiga(riga)
        if (!errore) continue
        nuovi[riga.clientId] = errore
        if (primoGiorno === null) primoGiorno = pasto.giornoSettimana
      }
    }
  } else if (modalitaAttiva.value === 'ESEMPI') {
    for (const riga of esempiLocali.value.flatMap((e) => e.righe)) {
      const errore = erroreGrammiRiga(riga)
      if (errore) nuovi[riga.clientId] = errore
    }
  }
  erroriGrammi.value = nuovi
  const giornoConErrore = primoGiorno as GiornoSettimana | null
  if (giornoConErrore && !pastiLocali.value.some((p) => p.giornoSettimana === giornoSelezionato.value
    && p.righe.some((r) => nuovi[r.clientId]))) {
    giornoSelezionato.value = giornoConErrore
  }
  return Object.keys(nuovi).length === 0
}

const salvataggioInCorso = ref(false)
// Dopo "Salva" si resta sulla pagina (il piano si costruisce in più passaggi): la barra in fondo dice quando è
// stato salvato l'ultima volta, anche riaprendo il piano ("Salvato il 20 nov alle 16:30"), e finché non si
// modifica nulla mostra solo "Chiudi" (deciso il 28/11/2026). L'istante è aggiornatoIl del piano, che cambia
// anche con l'attivazione.
const ultimoSalvataggio = computed(() =>
  piano.value?.aggiornatoIl ? fraseUltimoSalvataggio(piano.value.aggiornatoIl) : null,
)

// Data di partenza validata solo prima del primo salvataggio: dopo diventa immutabile e non
// è più mostrata come campo modificabile (vedi il v-else nel template).
function validaCampi(): boolean {
  const nuoviErrori: Record<string, string> = {}
  const assegna = (chiave: string, messaggio: string | undefined) => {
    if (messaggio) nuoviErrori[chiave] = messaggio
  }

  if (!piano.value) assegna('dataInizio', erroreDataInizioPiano(dataInizioInput.value, dataInizioNonValida.value))
  assegna('dataFine', erroreDataFinePiano(dataFineInput.value, dataInizioEffettiva.value, dataFineNonValida.value))
  assegna('obiettivoKcal', erroreObiettivoKcal(obiettivoKcalInput.value))

  errori.value = nuoviErrori
  const grammiValidi = validaGrammi()
  const valido = Object.keys(nuoviErrori).length === 0 && grammiValidi
  // I campi validati stanno in cima alla pagina e "Salva" in fondo: senza questo, il clic sembrava
  // non fare nulla. Si porta in vista il primo campo con errore.
  if (!valido) scorriAlPrimoErrore()
  return valido
}

// Creazione del piano ripetibile: se la risposta di "crea" va persa, il nuovo tentativo riceve lo
// stesso piano invece di crearne un secondo (bug S4 della verifica 3).
const creazione = creazioneRipetibile<PianoAlimentare>()
// L'ultimo salvataggio è finito senza risposta (rete o timeout): il server potrebbe averlo applicato lo stesso,
// e allora la versione locale è vecchia di uno (bug S2 della verifica 3).
let esitoIncerto = false

/**
 * Dopo un salvataggio senza risposta, la versione da mandare: se sul server il piano è avanzato esattamente di una
 * versione, quella modifica è quasi certamente il salvataggio di cui si è persa la risposta, e si riparte da lì.
 * Più di una versione vuol dire un'altra scheda: si lascia la versione locale e il backend segnala il conflitto.
 */
async function versioneDopoEsitoIncerto(id: string, versioneLocale: number | undefined) {
  if (!esitoIncerto || versioneLocale === undefined) return versioneLocale
  const sulServer = await dettaglio(id)
  esitoIncerto = false
  if (sulServer.versione === versioneLocale + 1) {
    piano.value = { ...piano.value!, versione: sulServer.versione, stato: sulServer.stato, aggiornatoIl: sulServer.aggiornatoIl }
    return sulServer.versione
  }
  return versioneLocale
}

async function salva(): Promise<boolean> {
  if (solaLettura.value || salvataggioInCorso.value) return false
  if (!piano.value && !pazienteSelezionato.value) return false
  if (!validaCampi()) return false
  salvataggioInCorso.value = true
  // Quello che si invia, per capire alla risposta se nel frattempo è stato modificato qualcosa (bug S3).
  const contenutoInviato = JSON.parse(JSON.stringify(contenutoLocale())) as unknown[]
  try {
    let id = piano.value?.id
    let versione = piano.value?.versione
    if (!id) {
      // Primo salvataggio: il piano non esiste ancora sul server, lo si crea ora
      // (non alla scelta di paziente/modalità) e gli si applica subito il resto sotto.
      const richiesta = {
        pazienteId: pazienteSelezionato.value!.id,
        nome: nome.value.trim(),
        modalita: modalitaAttiva.value,
        dataInizio: dataInizioInput.value || undefined,
      }
      const creaNuovo = (chiave: string) => crea(richiesta, chiave)
      const creato = await creazione.salva(creaNuovo, (esistente) => {
        // Nome e modalità li corregge l'aggiornamento sotto. Paziente e data d'inizio di un piano salvato non
        // cambiano più: la bozza vuota del primo tentativo si toglie e se ne crea un'altra.
        const stessaBase = esistente.pazienteId === richiesta.pazienteId
          && (esistente.dataInizio ?? '') === (richiesta.dataInizio ?? '')
        return stessaBase ? Promise.resolve(esistente) : creazione.sostituisci(() => eliminaApi(esistente.id), creaNuovo)
      })
      id = creato.id
      versione = creato.versione
      // Da qui il piano esiste: se l'aggiornamento sotto non riesce, il prossimo "Salva" lo aggiorna invece di
      // crearne un altro (bug S1 della verifica 3). Il contenuto locale resta com'è, non è ancora sul server.
      piano.value = creato
      // Stessa pagina, nuovo indirizzo: non è un'uscita, anche se le modifiche non sono ancora salvate.
      consentiUscita()
      router.replace(`/piani-alimentari/${id}`)
    } else {
      versione = await versioneDopoEsitoIncerto(id, versione)
    }
    const aggiornato = await aggiorna(id, {
      versione,
      modalita: modalitaAttiva.value,
      nome: nome.value.trim(),
      dataFine: dataFineInput.value || null,
      obiettivoKcal: numeroItalianoOpzionale(obiettivoKcalInput.value) ?? null,
      pasti: modalitaAttiva.value === 'PASTI'
        ? pastiLocali.value.map((p) => ({
            giornoSettimana: p.giornoSettimana,
            nome: p.nome,
            tipo: p.tipo,
            nota: p.nota,
            righe: p.righe.map(({ clientId: _clientId, ...resto }) => resto),
          }))
        : null,
      giorniMacroTarget: modalitaAttiva.value === 'MACRO'
        ? giorniMacroLocali.value.map((g) => ({
            giornoSettimana: g.giornoSettimana,
            kcalTarget: numeroItalianoOpzionale(g.kcalTarget) ?? null,
            proteineTarget: numeroItalianoOpzionale(g.proteineTarget) ?? null,
            carboidratiTarget: numeroItalianoOpzionale(g.carboidratiTarget) ?? null,
            grassiTarget: numeroItalianoOpzionale(g.grassiTarget) ?? null,
            nota: g.nota,
          }))
        : null,
      esempi: modalitaAttiva.value === 'ESEMPI'
        ? esempiLocali.value.map((e) => ({
            tipoPasto: e.tipoPasto,
            nome: e.nome,
            nota: e.nota,
            righe: e.righe.map(({ clientId: _clientId, ...resto }) => resto),
          }))
        : null,
    })
    if (JSON.stringify(contenutoLocale()) === JSON.stringify(contenutoInviato)) {
      applicaPiano(aggiornato)
    } else {
      // Modificato durante il salvataggio (bug S3): si prende dal server solo lo stato del piano (versione, data
      // dell'ultimo salvataggio…) e si lasciano i campi come sono, che restano "Modifiche non salvate".
      piano.value = aggiornato
      firmaBase.value = firma(null, contenutoInviato)
    }
    toast.success('Piano salvato.')
    return true
  } catch (errore) {
    if (errore instanceof ErroreRete) esitoIncerto = true
    // Conflitto con un'altra scheda: il messaggio del backend dice di ricaricare; le modifiche
    // restano nei campi, così si possono ricopiare dopo aver ricaricato.
    toast.error(errore instanceof ConflittoPianoError
      ? errore.message
      : messaggioErroreSalvataggio(errore, 'Non è stato possibile salvare il piano. Controlla i dati e riprova.'))
    return false
  } finally {
    salvataggioInCorso.value = false
  }
}

// Un piano con inizio futuro resta in bozza: si attiva da quel giorno (la data di un piano salvato non cambia più).
const inizioFuturo = computed(() => (piano.value?.dataInizio ?? dataInizioInput.value) > oggiIso())

const attivazioneInCorso = ref(false)

// Prima di attivare si chiede conferma (deciso il 28/11/2026) se il paziente ha già un piano attivo, che
// verrà concluso, o se il piano è vuoto, tutto o in qualche giorno. Una sola finestra per tutti i casi.
const pianoVuoto = computed(() => {
  if (modalitaAttiva.value === 'PASTI') return !pastiLocali.value.some((p) => p.righe.length > 0)
  if (modalitaAttiva.value === 'MACRO') {
    return !giorniMacroLocali.value.some((g) => g.kcalTarget || g.proteineTarget || g.carboidratiTarget || g.grassiTarget)
  }
  return !esempiLocali.value.some((e) => e.righe.length > 0)
})
/** Giorni senza alimenti (o senza target): attivando si avvisa, perché se ne vede uno alla volta. Gli Esempi non hanno giorni. */
const giorniVuoti = computed(() => {
  if (modalitaAttiva.value === 'ESEMPI') return []
  return GIORNI.filter(({ chiave }) => {
    if (modalitaAttiva.value === 'PASTI') return !pastiLocali.value.some((p) => p.giornoSettimana === chiave && p.righe.length > 0)
    const g = giorniMacroLocali.value.find((m) => m.giornoSettimana === chiave)
    return !g || !(g.kcalTarget || g.proteineTarget || g.carboidratiTarget || g.grassiTarget)
  })
})
const avvisoContenuto = computed(() => {
  if (pianoVuoto.value) return CONTENUTO_MANCANTE[modalitaAttiva.value]
  const nomi = giorniVuoti.value.map((g) => g.etichetta.toLowerCase())
  if (!nomi.length) return null
  if (nomi.length > 3) return `${nomi.length} giorni su 7 sono vuoti.`
  const elenco = nomi.length === 1 ? nomi[0]! : `${nomi.slice(0, -1).join(', ')} e ${nomi[nomi.length - 1]}`
  return `${elenco.replace(/^./, (c) => c.toUpperCase())} ${nomi.length === 1 ? 'è vuoto' : 'sono vuoti'}.`
})
/** Salvata la bozza, il passo dopo sta anche nella barra in fondo: il pulsante in testa è ormai fuori schermo. */
const attivabileDallaBarra = computed(() => piano.value?.stato === 'BOZZA' && !pazienteArchiviato.value && !inizioFuturo.value)
const CONTENUTO_MANCANTE: Record<ModalitaPiano, string> = {
  PASTI: 'Il piano non contiene ancora alimenti.',
  MACRO: 'Il piano non contiene ancora obiettivi di macronutrienti.',
  ESEMPI: 'Il piano non contiene ancora esempi con alimenti.',
}
const pianoAttivoDaConcludere = ref<{ nome: string; dataInizio: string; dataFine: string | null } | null>(null)
const confermaAttivazioneAperta = ref(false)

/** «Attiva piano» sparisce quando il piano è attivo: il fuoco passa a «Note», che ne prende il posto. */
function fuocoAttivazione(evento?: Event) {
  evento?.preventDefault()
  const pulsante = (nome: string) => document.querySelector<HTMLElement>(`[data-test="${nome}"]`)
  portaFuoco(pulsante('attiva-piano') ?? pulsante('apri-note'))
}

async function richiediAttivazione() {
  if (!piano.value || attivazioneInCorso.value) return
  // Prima i controlli del form (data di fine obbligatoria compresa): la conferma arriva solo se si può salvare.
  if (!validaCampi()) return
  attivazioneInCorso.value = true
  pianoAttivoDaConcludere.value = null
  try {
    const attivi = await cercaPiani({ pazienteId: piano.value.pazienteId, stato: 'ATTIVO', dimensione: 5 })
    const altro = attivi.contenuto.find((p) => p.id !== piano.value?.id)
    if (altro) pianoAttivoDaConcludere.value = { nome: altro.nome, dataInizio: altro.dataInizio, dataFine: altro.dataFine }
  } catch {
    // Senza l'elenco si chiede comunque conferma: il backend conclude il precedente in ogni caso.
  } finally {
    attivazioneInCorso.value = false
  }
  if (pianoAttivoDaConcludere.value || avvisoContenuto.value) {
    confermaAttivazioneAperta.value = true
    return
  }
  await attivaPiano()
}

function periodoPiano(p: { dataInizio: string; dataFine: string | null }) {
  const dal = formattaDataItalianaConMese(p.dataInizio)
  return p.dataFine ? `${conArticolo('dal', dal)} ${conArticolo('al', formattaDataItalianaConMese(p.dataFine))}` : conArticolo('dal', dal)
}

async function confermaAttivazione() {
  confermaAttivazioneAperta.value = false
  await attivaPiano()
}

async function attivaPiano() {
  if (!piano.value) return
  attivazioneInCorso.value = true
  try {
    const salvataggioRiuscito = await salva()
    if (!salvataggioRiuscito) return
    await attivaApi(piano.value.id)
    applicaPiano(await dettaglio(piano.value.id))
    toast.success('Piano attivato.')
  } catch (errore) {
    // Senza risposta l'attivazione potrebbe essere avvenuta lo stesso: si controlla prima di dare l'errore.
    if (errore instanceof ErroreRete && piano.value) {
      esitoIncerto = true
      try {
        const sulServer = await dettaglio(piano.value.id)
        esitoIncerto = false
        if (sulServer.stato === 'ATTIVO') {
          applicaPiano(sulServer)
          toast.success('Piano attivato.')
          return
        }
      } catch {
        // Ancora senza rete: resta l'errore sotto, e il prossimo salvataggio ricontrolla la versione.
      }
    }
    toast.error(errore instanceof ConflittoPianoError
      ? errore.message
      : messaggioErroreSalvataggio(errore, 'Non è stato possibile attivare il piano.'))
  } finally {
    attivazioneInCorso.value = false
    // Senza attivazione si interviene solo se il pulsante, disattivato nell'attesa, ha perso il fuoco.
    void nextTick(() => {
      if (piano.value?.stato === 'ATTIVO' || document.activeElement === document.body) fuocoAttivazione()
    })
  }
}

/** Apre "Nuovo piano" precompilato con la versione salvata di questo piano: le modifiche non salvate qui non passano alla copia. */
async function duplicaPiano() {
  if (!piano.value) return
  const idOrigine = piano.value.id
  // Le modifiche non salvate del piano aperto andrebbero perse: prima si chiede, poi si naviga.
  chiediUscita(async () => {
    consentiUscita()
    await router.push(`/piani-alimentari/nuovo?duplicaDa=${idOrigine}${pazienteIdQuery ? `&pazienteId=${pazienteIdQuery}` : ''}`)
    // Cambia solo la rotta, il componente è lo stesso e Vue lo riusa: la copia si carica a mano.
    await caricaCopia(idOrigine)
  })
}

const confermaEliminaAperta = ref(false)
const eliminazioneInCorso = ref(false)
async function confermaElimina() {
  if (!piano.value) return
  eliminazioneInCorso.value = true
  try {
    await eliminaApi(piano.value.id)
    toast.success('Piano eliminato.')
    consentiUscita()
    router.push('/piani-alimentari')
  } catch {
    toast.error('Non è stato possibile eliminare il piano.')
  } finally {
    eliminazioneInCorso.value = false
    confermaEliminaAperta.value = false
  }
}

// "Stampa PDF" stampa PianoStampa (documento a parte, sempre chiaro), non la pagina dell'editor: bug 04.
// Riflette ciò che è a schermo, comprese le modifiche non ancora salvate.
const auth = useAuthStore()
const professionistaStampa = computed(() =>
  auth.professionista ? `${auth.professionista.nome} ${auth.professionista.cognome}` : null,
)
// Il browser usa il titolo della pagina come nome del PDF e nell'intestazione del foglio: durante la stampa
// diventa "Piano alimentare - Paziente - Nome piano" (prima tutti i file si chiamavano "Hexis Nutrition").
// Si ripristina su "afterprint", che arriva anche se la finestra di stampa viene annullata.
function stampaPdf() {
  const titoloPagina = document.title
  document.title = ['Piano alimentare', nomePazienteVisualizzato.value, nome.value.trim()].filter(Boolean).join(' - ')
  window.addEventListener('afterprint', () => { document.title = titoloPagina }, { once: true })
  window.print()
}
</script>

<template>
  <AppShell>
    <div v-if="caricamento" class="space-y-4">
      <div aria-hidden="true" class="h-8 w-60 max-w-full rounded-lg bg-(--hover) motion-safe:animate-pulse" />
      <CaricamentoLista schede etichetta="Caricamento del piano alimentare" :righe="3" />
    </div>
    <div v-else-if="erroreCaricamento" class="flex flex-col gap-4">
      <Button as-child variant="ghost-primary" size="sm" class="group -mb-2 -ml-2.5 w-fit font-semibold">
        <router-link :to="linkIndietro" data-test="link-indietro" @click.capture.prevent="tornaIndietro">
          <ArrowLeft aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:-translate-x-0.5" />
          {{ testoLinkIndietro }}
        </router-link>
      </Button>
      <h1 class="font-heading text-3xl text-(--fg)">Piano alimentare</h1>
      <div class="rounded-2xl border border-(--bd) bg-(--surf)">
        <!-- Se non esiste, riprovare non serve: resta il link per tornare indietro. -->
        <StatoVuoto v-if="nonTrovato" :icona="SearchX" :titolo="erroreCaricamento" livello="h2" role="status" />
        <ErroreLista v-else :messaggio="erroreCaricamento" @riprova="caricaPagina" />
      </div>
    </div>

    <div v-else class="flex flex-col gap-4">
      <Button as-child variant="ghost-primary" size="sm" class="group -mb-2 -ml-2.5 w-fit font-semibold print:hidden">
        <router-link :to="linkIndietro" data-test="link-indietro" @click.capture.prevent="annulla">
          <ArrowLeft aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:-translate-x-0.5" />
          {{ testoLinkIndietro }}
        </router-link>
      </Button>

      <div v-if="!pronto">
        <h1 class="font-heading text-3xl text-(--fg)">Nuovo piano alimentare</h1>
        <p class="mb-4 mt-1 text-sm text-(--fg3)">Seleziona il paziente per cui creare il nuovo piano.</p>
        <SelezionaPazienteCombobox v-model="pazienteSelezionato" con-nuovo-paziente />
      </div>

      <template v-else>
        <!-- Il titolo a schermo è un campo: questo dà un nome alla pagina per i lettori di schermo. -->
        <h1 class="sr-only">{{ nome || 'Nuovo piano alimentare' }}</h1>
        <div class="flex flex-col items-start justify-between gap-3 print:hidden sm:flex-row sm:gap-4 lg:items-end">
          <div class="min-w-0 max-w-full">
            <router-link
              v-if="idPazienteVisualizzato"
              :to="`/pazienti/${idPazienteVisualizzato}`"
              data-test="link-paziente"
              class="mb-3 inline-flex items-center gap-2.5 rounded-xl border border-(--bd) bg-(--surf) py-1.5 pl-1.5 pr-3.5 transition-colors hover:border-(--sage)"
            >
              <span
                data-test="avatar-paziente"
                class="flex h-8 w-8 flex-none items-center justify-center rounded-full font-heading text-xs font-bold"
                :class="BADGE_STATO[statoPagina].classi"
              >
                {{ inizialiPazienteVisualizzato }}
              </span>
              <span class="text-sm font-semibold text-(--fg)">{{ nomePazienteVisualizzato }}</span>
            </router-link>
            <div class="flex flex-wrap items-center gap-x-3 gap-y-1">
              <div class="flex min-w-0 max-w-full items-center gap-2">
                <!-- Un nome lungo va a capo invece di tagliarsi; resta un testo su una riga sola, senza Invio. -->
                <Textarea :model-value="nome" rows="1" :maxlength="LIMITI_CAMPI.nomePiano" aria-label="Nome del piano" :readonly="solaLettura" @update:model-value="(v) => (nome = String(v).replace(/\s*\n\s*/g, ' '))" @keydown.enter.prevent class="min-h-0 w-auto min-w-0 max-w-full resize-none field-sizing-content break-words font-heading text-xl! sm:text-3xl! text-(--fg)! border-0 p-0 dark:bg-transparent disabled:bg-transparent dark:disabled:bg-transparent" />
                <Pencil v-if="!solaLettura" :size="16" class="shrink-0 text-(--fg4)" />
              </div>
              <span
                data-test="badge-stato" :data-stato="statoPagina"
                class="inline-flex shrink-0 items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-bold"
                :class="BADGE_STATO[statoPagina].classi"
              >
                <span class="h-1.5 w-1.5 rounded-full bg-current" />
                {{ BADGE_STATO[statoPagina].etichetta }}
              </span>
            </div>
            <p v-if="sottotitolo" class="mt-1 text-sm text-(--fg3)">{{ sottotitolo }}</p>
          </div>
          <div class="flex shrink-0 items-center gap-2">
            <Button v-if="piano && statoPagina !== 'BOZZA'" type="button" variant="neutral" data-test="apri-note" @click="noteAperte = true">
              <StickyNote :size="16" />
              Note
              <span data-test="contatore-note" class="rounded-full bg-(--hover) px-1.5 text-[11px] font-bold text-(--fg3)">{{ note.length }}</span>
            </Button>
            <!-- Con inizio futuro il pulsante resta, disattivato, e dice da quando si può attivare. -->
            <Button
              v-if="piano && statoPagina === 'BOZZA' && !pazienteArchiviato"
              type="button" variant="secondary" data-test="attiva-piano"
              :disabled="attivazioneInCorso || inizioFuturo"
              @click="richiediAttivazione"
            >
              <CircleCheck />
              {{ inizioFuturo ? `Attivabile ${conArticolo('dal', formattaDataItalianaConMese(piano.dataInizio))}` : 'Attiva piano' }}
            </Button>
            <DropdownMenu v-if="piano">
              <DropdownMenuTrigger as-child>
                <Button type="button" data-test="opzioni-piano" variant="neutral" size="icon" aria-label="Altre opzioni" title="Altre opzioni">
                  <MoreHorizontal :size="16" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" class="w-56">
                <DropdownMenuItem v-if="!pazienteArchiviato" data-test="duplica-piano" class="cursor-pointer" @click="duplicaPiano">
                  <Copy />
                  Duplica piano
                </DropdownMenuItem>
                <DropdownMenuItem data-test="stampa-pdf" class="cursor-pointer" @click="stampaPdf">
                  <Printer />
                  Stampa PDF
                </DropdownMenuItem>
                <DropdownMenuSeparator v-if="statoPagina === 'BOZZA' && !pazienteArchiviato" />
                <DropdownMenuItem
                  v-if="statoPagina === 'BOZZA' && !pazienteArchiviato" data-test="elimina-piano"
                  variant="destructive" class="cursor-pointer text-(--danger) focus:text-(--danger)"
                  @click="confermaEliminaAperta = true"
                >
                  <Trash2 />
                  Elimina
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </div>

        <div
          v-if="solaLettura" data-test="riquadro-sola-lettura"
          class="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 rounded-xl border border-(--bd) bg-(--surf) px-4 py-3 text-sm text-(--fg2) print:hidden"
        >
          <span>{{ testoRiquadroSolaLettura }}</span>
          <span class="flex flex-wrap items-center gap-x-4 gap-y-1">
            <Button v-if="statoPagina !== 'BOZZA'" type="button" variant="link" data-test="link-note" class="h-auto px-0 font-semibold" @click="noteAperte = true">
              Vedi note
            </Button>
            <Button v-if="statoPagina === 'CONCLUSO' && !pazienteArchiviato" type="button" variant="neutral" size="sm" data-test="duplica-piano-riquadro" @click="duplicaPiano">
              <Copy /> Duplica piano
            </Button>
            <Button v-if="pazienteArchiviato && piano" as-child variant="link" class="h-auto px-0 font-semibold">
              <router-link :to="`/pazienti/${piano.pazienteId}`" data-test="link-scheda-archiviato">Apri la scheda</router-link>
            </Button>
          </span>
        </div>

        <!-- Su mobile le tre voci si dividono la riga e vanno a capo al loro interno: nessuna resta fuori schermo. -->
        <div v-if="modalitaModificabile" class="flex w-full gap-1 rounded-xl border border-(--bd2) p-1 print:hidden sm:w-fit sm:gap-2">
          <Button
            v-for="opzione in (['PASTI', 'MACRO', 'ESEMPI'] as ModalitaPiano[])"
            :key="opzione"
            type="button"
            variant="ghost"
            :aria-pressed="modalitaScelta === opzione"
            class="h-auto min-w-0 flex-1 whitespace-normal pointer-coarse:min-h-10 rounded-lg px-2 py-2 text-xs leading-tight font-bold sm:flex-none sm:px-3 sm:text-sm"
            :class="modalitaScelta === opzione ? 'bg-(--surf) text-(--green)' : 'text-(--fg3)'"
            @click="selezionaModalita(opzione)"
          >
            {{ ETICHETTA_MODALITA[opzione] }}
          </Button>
        </div>

        <!-- In sola lettura i fieldset disabilitano i controlli che contengono (campi, date, pulsanti).
             Restano fuori i selettori del giorno, che servono solo a navigare. -->
        <!-- Un pannello solo per date, kcal al giorno e settimana: le kcal scritte nella fascia sono la linea del grafico.
             Negli Esempi, che non hanno giorni, resta la fascia. -->
        <section ref="pannelloSettimana" aria-label="Date, kcal al giorno e settimana del piano" class="overflow-hidden rounded-2xl border border-(--bd) bg-(--surf) shadow-(--elev) print:hidden">
        <fieldset :disabled="solaLettura" class="contents" :class="classiSolaLettura">
        <div class="@container bg-(--mint) text-(--green-d)">
          <!-- Da stretto, con la data di partenza ormai fissa, questa sta in una riga piccola e i due campi affiancati. -->
          <div data-test="fascia-piano" class="grid grid-cols-[minmax(0,1fr)_minmax(9rem,1fr)] items-start justify-start gap-x-3 gap-y-2 px-3 py-2.5 @min-[36rem]:flex @min-[36rem]:flex-wrap @min-[36rem]:gap-x-7 @min-[36rem]:px-4">
            <div v-if="piano" class="col-span-2 flex items-center gap-2 @min-[36rem]:min-h-(--comando)">
              <span class="text-xs font-medium">Data di partenza</span>
              <span class="font-heading text-sm text-(--fg) @min-[36rem]:text-base">{{ formattaDataItalianaConMese(piano.dataInizio) }}</span>
            </div>
            <div v-else class="flex min-w-0 flex-col gap-1 @min-[36rem]:flex-row @min-[36rem]:flex-wrap @min-[36rem]:items-center @min-[36rem]:gap-x-2 @min-[36rem]:[&>p]:w-0 @min-[36rem]:[&>p]:min-w-full">
              <label for="data-inizio" class="text-xs font-medium">Data di partenza*</label>
              <div class="w-full @min-[36rem]:w-40">
                <DatePicker
                  id="data-inizio" digitabile :model-value="dataInizioInput" @update:model-value="onDataInizioChange"
                  v-model:non-valido="dataInizioNonValida"
                  @controlla="controllaDataInizio"
                  :aria-invalid="!!errori.dataInizio"
                  :aria-describedby="errori.dataInizio ? 'piano-errore-data-inizio' : undefined"
                  class="border-(--sage) dark:border-(--sage) bg-(--surf) dark:bg-(--surf) hover:bg-(--surf) dark:hover:bg-(--surf) aria-expanded:bg-(--surf) dark:aria-expanded:bg-(--surf) text-base font-semibold"
                />
              </div>
              <p v-if="errori.dataInizio" id="piano-errore-data-inizio" data-errore class="text-xs font-medium text-(--danger)">{{ errori.dataInizio }}</p>
            </div>

            <template v-if="solaLettura">
              <div class="col-span-2 flex items-center gap-2 @min-[36rem]:min-h-(--comando)" data-test="kcal-lettura">
                <span class="text-xs font-medium">Kcal al giorno</span>
                <span class="font-heading text-sm text-(--fg) @min-[36rem]:text-base">{{ obiettivoKcalInput || 'Non indicate' }}</span>
              </div>
              <div class="col-span-2 flex items-center gap-2 @min-[36rem]:min-h-(--comando)" data-test="fine-lettura">
                <span class="text-xs font-medium">Fine piano</span>
                <span class="font-heading text-sm text-(--fg) @min-[36rem]:text-base">{{ dataFineInput ? formattaDataItalianaConMese(dataFineInput) : 'Non indicata' }}</span>
              </div>
            </template>
            <template v-else>
            <div class="flex min-w-0 flex-col gap-1 @min-[36rem]:flex-row @min-[36rem]:flex-wrap @min-[36rem]:items-center @min-[36rem]:gap-x-2 @min-[36rem]:[&>p]:w-0 @min-[36rem]:[&>p]:min-w-full">
              <label for="obiettivo-kcal" class="text-xs font-medium">Kcal al giorno*</label>
              <span class="flex items-center gap-2">
                <Input
                  id="obiettivo-kcal"
                  data-test="obiettivo-kcal-input"
                  type="text" inputmode="numeric" class="w-20 border-(--sage) bg-(--surf) text-base font-semibold text-(--fg)"
                  :model-value="obiettivoKcalInput"
                  :placeholder="suggerimentoObiettivo ? String(Math.round(suggerimentoObiettivo.kcal)) : undefined"
                  :aria-invalid="!!errori.obiettivoKcal" :aria-describedby="errori.obiettivoKcal ? 'piano-errore-obiettivoKcal' : 'piano-nota-obiettivoKcal'"
                  @keydown="bloccaTastoNonIntero"
                  @update:model-value="onObiettivoKcalInput"
                />
              </span>
              <p id="piano-errore-obiettivoKcal" v-if="errori.obiettivoKcal" data-errore class="text-xs font-medium text-(--danger)">{{ errori.obiettivoKcal }}</p>
              <p v-else-if="notaObiettivoKcal" id="piano-nota-obiettivoKcal" data-test="obiettivo-kcal-info" class="text-xs text-(--fg2)">{{ notaObiettivoKcal }}</p>
            </div>

            <div class="flex min-w-0 flex-col gap-1 @min-[36rem]:flex-row @min-[36rem]:flex-wrap @min-[36rem]:items-center @min-[36rem]:gap-x-2 @min-[36rem]:[&>p]:w-0 @min-[36rem]:[&>p]:min-w-full" :class="!piano && 'col-span-2'">
              <label for="data-fine" class="text-xs font-medium">Fine piano*</label>
              <div class="w-full @min-[36rem]:w-40">
                <DatePicker
                  id="data-fine" digitabile :model-value="dataFineInput" @update:model-value="onDataFineChange"
                  v-model:non-valido="dataFineNonValida"
                  @controlla="controllaDataFine"
                  :aria-invalid="!!errori.dataFine"
                  :aria-describedby="errori.dataFine ? 'piano-errore-data-fine' : undefined"
                  class="border-(--sage) dark:border-(--sage) bg-(--surf) dark:bg-(--surf) hover:bg-(--surf) dark:hover:bg-(--surf) aria-expanded:bg-(--surf) dark:aria-expanded:bg-(--surf) text-base font-semibold"
                />
              </div>
              <p v-if="errori.dataFine" id="piano-errore-data-fine" data-errore class="text-xs font-medium text-(--danger)">{{ errori.dataFine }}</p>
            </div>
            </template>
          </div>
        </div>
        </fieldset>
        <!-- Fuori dal fieldset: anche in un piano concluso i giorni si cambiano. -->
        <SettimanaPiano v-if="modalitaAttiva !== 'ESEMPI'" v-model="giornoSelezionato" :giorni="settimana" :obiettivo="obiettivoKcalNumero" />
        </section>

        <fieldset :disabled="solaLettura" class="contents" :class="classiSolaLettura">
        <!-- Esempi intercambiabili (ridisegno 2026-11-25): una sezione per categoria con titolo e numero
             di esempi; ogni esempio è una scheda bianca "Esempio N" con i totali in fondo, così gli
             esempi della stessa categoria si confrontano a colpo d'occhio. Prima: grigio su grigio,
             tre contenitori annidati, titolo uguale alla categoria e nessuna kcal. -->
        <div v-if="modalitaAttiva === 'ESEMPI'" class="flex flex-col gap-8">
          <section
            v-for="categoria in CATEGORIE_ESEMPI"
            :key="categoria.tipo"
            :data-test="`sezione-esempi-${categoria.tipo}`"
          >
            <div class="mb-3 flex flex-wrap items-center gap-x-3 gap-y-2">
              <h3 class="font-heading text-lg text-(--fg)">{{ categoria.etichetta }}</h3>
              <span class="text-xs text-(--fg3)">
                {{ esempiPerCategoria(categoria.tipo).length === 1 ? '1 esempio' : `${esempiPerCategoria(categoria.tipo).length} esempi` }}
              </span>
            </div>

            <div class="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-3">
              <article
                v-for="esempio in esempiPerCategoria(categoria.tipo)"
                :key="esempio.clientId"
                data-test="card-esempio"
                class="flex flex-col rounded-xl border border-(--bd) bg-(--surf)"
              >
                <!-- Titolo dell'esempio, modificabile, e menu -->
                <div class="flex items-center gap-2 px-4 pb-2 pt-3">
                  <div class="flex min-w-0 flex-1 items-center gap-1.5">
                    <Input
                      v-model="esempio.nome"
                      :maxlength="LIMITI_CAMPI.nomePasto"
                      :readonly="solaLettura"
                      aria-label="Nome dell'esempio"
                      class="w-auto max-w-full min-w-0 field-sizing-content border-0 bg-transparent dark:bg-transparent disabled:bg-transparent dark:disabled:bg-transparent p-0 text-sm! font-semibold text-(--fg) rounded-sm focus-visible:ring-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ring) focus-visible:outline-solid"
                    />
                    <Pencil v-if="!solaLettura" :size="12" class="shrink-0 text-(--fg4)" />
                  </div>
                  <DropdownMenu v-if="!solaLettura">
                    <DropdownMenuTrigger as-child>
                      <Button type="button" variant="ghost" size="icon-sm" aria-label="Opzioni esempio" title="Opzioni esempio">
                        <MoreHorizontal :size="16" />
                      </Button>
                    </DropdownMenuTrigger>
                    <DropdownMenuContent align="end">
                      <DropdownMenuItem
                        variant="destructive" class="cursor-pointer text-(--danger) focus:text-(--danger)"
                        data-test="rimuovi-esempio"
                        @click="chiediRimuoviEsempio(esempio.clientId)"
                      >
                        <Trash2 />
                        Elimina esempio
                      </DropdownMenuItem>
                    </DropdownMenuContent>
                  </DropdownMenu>
                </div>

                <!-- Alimenti: nome, grammi e kcal della riga -->
                <ul v-if="esempio.righe.length" class="divide-y divide-(--div) border-t border-(--div)">
                  <li v-for="riga in esempio.righe" :key="riga.clientId" class="flex flex-wrap items-center gap-x-2 gap-y-1 px-4 py-2">
                    <span class="min-w-0 flex-1 wrap-break-word text-sm text-(--fg)">{{ nomeAlimentoLeggibile(riga.nome) }}</span>
                    <span class="flex shrink-0 items-center gap-1">
                      <Input
                        type="text" inputmode="decimal" class="h-(--comando-sm) w-14 text-right text-xs"
                        :readonly="solaLettura"
                        :aria-label="`Grammi di ${nomeAlimentoLeggibile(riga.nome)}`"
                        :model-value="grammiVisualizzati(riga)" @keydown="bloccaTastoNonNumerico"
                        :aria-invalid="!!erroriGrammi[riga.clientId]"
                        :aria-describedby="erroriGrammi[riga.clientId] ? `errore-grammi-${riga.clientId}` : undefined"
                        @update:model-value="(v) => onGrammiInputEsempio(esempio.clientId, riga.clientId, v)"
                      />
                      <span class="text-xs text-(--fg3)">g</span>
                    </span>
                    <span class="w-14 shrink-0 text-right text-xs tabular-nums text-(--fg3)">{{ Math.round(macroRiga(riga).kcal) }} kcal</span>
                    <Button
                      v-if="!solaLettura" type="button" variant="ghost" size="icon-sm" class="-mr-2"
                      data-test="sostituisci-alimento"
                      :aria-label="`Sostituisci ${nomeAlimentoLeggibile(riga.nome)}`" title="Sostituisci alimento"
                      @click="apriSostituisci(riga.clientId)"
                    >
                      <ArrowLeftRight :size="14" />
                    </Button>
                    <Button
                      v-if="!solaLettura"
                      type="button"
                      variant="rimuovi"
                      size="icon-sm" aria-label="Rimuovi alimento" title="Rimuovi alimento"
                      class="-mr-1.5"
                      @click="rimuoviRigaEsempio(esempio.clientId, riga.clientId)"
                    >
                      <X :size="14" />
                    </Button>
                    <p
                      v-if="erroriGrammi[riga.clientId]" :id="`errore-grammi-${riga.clientId}`"
                      data-errore class="basis-full text-xs font-medium text-(--danger)"
                    >{{ erroriGrammi[riga.clientId] }}</p>
                  </li>
                </ul>

                <div v-if="!solaLettura" class="px-4 py-3" :class="{ 'border-t border-(--div)': esempio.righe.length }">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1.5 rounded-lg border border-dashed border-(--bd2) px-3 py-1.5 pointer-coarse:min-h-10 text-xs font-semibold text-(--fg3) transition-colors hover:border-(--green) hover:text-(--green-d)"
                    @click="apriAggiungiAlimentoEsempio(esempio.clientId)"
                  >
                    <Plus :size="14" />
                    Aggiungi alimento
                  </button>
                </div>

                <!-- Nota -->
                <div class="flex items-start gap-2 border-t border-(--div) px-4 py-2">
                  <span class="whitespace-nowrap pt-px text-xs font-medium text-(--fg3)">Nota:</span>
                  <Textarea
                    data-test="esempio-nota"
                    :aria-label="`Nota di ${esempio.nome || 'questo esempio'}`"
                    :model-value="esempio.nota ?? ''"
                    :maxlength="LIMITI_CAMPI.notaPiano"
                    @update:model-value="(v) => (esempio.nota = String(v).trim() ? String(v) : null)"
                    rows="1"
                    placeholder="Sostituti, varianti…"
                    class="min-h-0 resize-none border-0 bg-transparent dark:bg-transparent disabled:bg-transparent dark:disabled:bg-transparent p-0 text-xs italic text-(--fg2) shadow-none rounded-sm focus-visible:ring-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ring) focus-visible:outline-solid"
                  />
                </div>

                <!-- Totali: il dato per confrontare gli esempi tra loro -->
                <div
                  data-test="totali-esempio"
                  class="mt-auto flex flex-wrap items-baseline gap-x-3 gap-y-1 rounded-b-xl border-t border-(--div) bg-(--soft) px-4 py-2.5 text-xs tabular-nums text-(--fg3)"
                >
                  <span><span class="font-heading text-base font-semibold text-(--fg)">{{ Math.round(totaliEsempio(esempio).kcal) }}</span> kcal</span>
                  <span>Prot. {{ Math.round(totaliEsempio(esempio).proteine) }} g</span>
                  <span>Carb. {{ Math.round(totaliEsempio(esempio).carboidrati) }} g</span>
                  <span>Grassi {{ Math.round(totaliEsempio(esempio).grassi) }} g</span>
                </div>
              </article>

              <!-- "Nuovo esempio" come scheda tratteggiata dove comparirà il nuovo esempio. -->
              <button
                v-if="!solaLettura"
                type="button"
                :data-test="`nuovo-esempio-${categoria.tipo}`"
                class="flex min-h-16 flex-col items-center justify-center gap-1.5 rounded-xl border border-dashed md:min-h-32 border-(--bd2) text-sm font-semibold text-(--fg3) transition-colors hover:border-(--green) hover:text-(--green-d)"
                @click="aggiungiEsempio(categoria.tipo)"
              >
                <Plus :size="18" />
                Nuovo esempio
              </button>
              <p
                v-else-if="esempiPerCategoria(categoria.tipo).length === 0"
                class="rounded-xl border border-dashed border-(--bd2) px-4 py-6 text-center text-sm text-(--fg3)"
              >
                Nessun esempio per {{ categoria.etichetta.toLowerCase() }}.
              </p>
            </div>
          </section>
        </div>

        </fieldset>

      <div v-if="modalitaAttiva === 'MACRO'">
        <!-- Target del giorno scelto nella settimana -->
        <fieldset :disabled="solaLettura" class="contents" :class="classiSolaLettura">
        <div v-if="macroDelGiornoSelezionato" class="rounded-2xl border border-(--bd) bg-(--surf) p-5">
          <div class="mb-4 flex flex-wrap items-center justify-between gap-2">
            <h3 class="font-heading text-base font-semibold text-(--fg)">
              Target macro di {{ etichettaGiorno.toLowerCase() }}
            </h3>
            <Button
              v-if="!solaLettura"
              type="button"
              variant="ghost-primary"
              size="sm"
              data-test="applica-a-tutti"
              @click="chiediMacroATuttiIGiorni"
            >
              <CopyCheck />
              Applica a tutti i giorni
            </Button>
          </div>

          <div class="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-(--fg3)">Kcal</span>
              <Input
                data-test="macro-target-kcal"
                type="text"
                inputmode="numeric"
                placeholder="—"
                :model-value="macroDelGiornoSelezionato.kcalTarget" 
                @keydown="bloccaTastoNonIntero"
                @update:model-value="(v) => (macroDelGiornoSelezionato!.kcalTarget = filtraKcal(String(v)))"
              />
            </label>

            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-(--fg3)">Proteine (g)</span>
              <Input
                type="text" 
                inputmode="decimal"
                placeholder="—"
                :model-value="macroDelGiornoSelezionato.proteineTarget" 
                @keydown="bloccaTastoNonNumerico"
                @update:model-value="(v) => (macroDelGiornoSelezionato!.proteineTarget = filtraDecimaleItaliano(String(v)))"
              />
            </label>

            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-(--fg3)">Carboidrati (g)</span>
              <Input
                type="text" 
                inputmode="decimal"
                placeholder="—"
                :model-value="macroDelGiornoSelezionato.carboidratiTarget" 
                @keydown="bloccaTastoNonNumerico"
                @update:model-value="(v) => (macroDelGiornoSelezionato!.carboidratiTarget = filtraDecimaleItaliano(String(v)))"
              />
            </label>

            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-(--fg3)">Grassi (g)</span>
              <Input
                type="text" 
                inputmode="decimal"
                placeholder="—"
                :model-value="macroDelGiornoSelezionato.grassiTarget" 
                @keydown="bloccaTastoNonNumerico"
                @update:model-value="(v) => (macroDelGiornoSelezionato!.grassiTarget = filtraDecimaleItaliano(String(v)))"
              />
            </label>
          </div>

          <p
            v-if="coerenzaMacroGiorno"
            data-test="coerenza-macro"
            class="mt-2 text-xs"
            :class="coerenzaMacroGiorno.incoerente ? 'text-(--warn-fg)' : 'text-(--fg3)'"
          >
            I macro corrispondono a {{ coerenzaMacroGiorno.daMacro.toLocaleString('it-IT') }} kcal<template v-if="coerenzaMacroGiorno.incoerente">: non tornano con le kcal del giorno.</template><template v-else>.</template>
          </p>

          <label class="mt-4 flex flex-col gap-1.5">
            <span class="text-xs font-medium text-(--fg3)">Nota</span>
            <Textarea
              data-test="macro-target-nota"
              :maxlength="LIMITI_CAMPI.notaPiano"
              :model-value="macroDelGiornoSelezionato.nota ?? ''"
              @update:model-value="(v) => (macroDelGiornoSelezionato!.nota = String(v).trim() ? String(v) : null)"
              rows="2"
              placeholder="Indicazioni per questo giorno…"
              class="resize-y text-xs"
            />
            <ContatoreCaratteri :valore="macroDelGiornoSelezionato.nota" :max="LIMITI_CAMPI.notaPiano" />
          </label>
        </div>
        </fieldset>
      </div>

      <div v-if="modalitaAttiva === 'PASTI'" class="flex flex-col gap-3">
          <!-- Sempre in vista mentre si scorre tra i pasti: è il riscontro che serve mentre si compone il giorno. -->
          <!-- Telefono: alta zero, così quando compare non sposta i pasti. -->
          <div class="sticky -top-4 z-10 -mb-3 h-0 sm:hidden print:hidden">
            <div v-if="pannelloFuoriVista" class="-mx-1 bg-(--bg) px-1 pt-2 pb-1">
              <RigaGiornoSottile
                :etichetta="etichettaGiorno" :kcal="totaliGiornoSelezionato.kcal" :obiettivo="obiettivoKcalNumero" @sposta="spostaGiorno"
              />
            </div>
          </div>
          <div class="sticky -top-4 z-10 -mx-1 -mt-2 hidden bg-(--bg) px-1 pt-2 pb-1 sm:block print:static">
            <RigaGiornoPiano :etichetta="etichettaGiorno" :misure="macroCardsGiorno" @sposta="spostaGiorno" />
          </div>
          <dl data-test="micro-giorno" class="flex flex-wrap gap-x-5 gap-y-1 px-1 text-xs">
            <div v-for="m in macroCardsPiccole" :key="m.label" class="flex items-baseline gap-1.5 whitespace-nowrap">
              <dt class="text-(--fg3)">{{ m.label }}</dt>
              <dd class="font-semibold text-(--fg)">{{ m.val }} {{ m.unit }}</dd>
            </div>
          </dl>

          <fieldset :disabled="solaLettura" class="contents" :class="classiSolaLettura">
          <div
            v-for="pasto in pastiDelGiorno" :key="pasto.clientId"
            data-test="card-pasto"
            class="@container overflow-hidden rounded-2xl border border-(--bd) bg-(--surf)"
          >
            <!-- Header pasto con angoli superiori protetti e bordo inferiore -->
            <div class="flex items-center justify-between gap-3 border-b border-(--div) bg-(--soft) px-4 py-3">
              <div class="flex min-w-0 flex-1 items-center gap-2">
                <!-- Largo quanto il testo: la matita resta accanto al nome invece di finire vicino alle kcal. -->
                <Input
                  v-model="pasto.nome"
                  :maxlength="LIMITI_CAMPI.nomePasto"
                  :readonly="solaLettura"
                  aria-label="Nome del pasto"
                  class="w-auto max-w-full min-w-0 field-sizing-content border-0 bg-transparent dark:bg-transparent disabled:bg-transparent dark:disabled:bg-transparent p-0 font-heading text-sm! font-semibold text-(--fg) rounded-sm focus-visible:ring-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ring) focus-visible:outline-solid"
                />
                <Pencil v-if="!solaLettura" :size="12" class="shrink-0 text-(--fg4)" />
              </div>
              <div class="flex items-center gap-3">
                <span class="text-xs font-medium text-(--fg3)">{{ kcalPasto(pasto) }} kcal</span>
                <DropdownMenu v-if="!solaLettura">
                  <DropdownMenuTrigger as-child>
                    <Button type="button" variant="ghost" size="icon-sm" aria-label="Opzioni pasto" title="Opzioni pasto">
                      <MoreHorizontal :size="16" />
                    </Button>
                  </DropdownMenuTrigger>
                  <DropdownMenuContent align="end">
                    <DropdownMenuItem data-test="duplica-pasto" class="cursor-pointer" @click="duplicaPasto(pasto.clientId)">
                      <Copy />
                      Duplica pasto
                    </DropdownMenuItem>
                    <DropdownMenuItem data-test="copia-pasto-altri-giorni" class="cursor-pointer" @click="chiediCopiaNegliAltriGiorni(pasto.clientId)">
                      <CalendarRange />
                      Copia negli altri giorni
                    </DropdownMenuItem>
                    <DropdownMenuSeparator />
                    <DropdownMenuItem
                      variant="destructive" class="cursor-pointer text-(--danger) focus:text-(--danger)"
                      @click="chiediRimuoviPasto(pasto.clientId)"
                    >
                      <Trash2 />
                      Elimina pasto
                    </DropdownMenuItem>
                  </DropdownMenuContent>
                </DropdownMenu>
              </div>
            </div>

            <!-- Card stretta (telefono, tablet): righe compatte invece della tabella, che scorreva di lato lasciando fuori la X.
                 Conta la larghezza della card e non dello schermo: a parità di schermo la barra laterale la cambia. -->
            <ul v-if="pasto.righe.length" data-test="righe-pasto-mobile" class="divide-y divide-(--div) @min-[44rem]:hidden">
              <li v-for="riga in pasto.righe" :key="riga.clientId" class="px-4 py-2.5">
                <div class="flex items-center gap-2">
                  <span class="min-w-0 flex-1 wrap-break-word text-sm font-semibold text-(--fg)">{{ nomeAlimentoLeggibile(riga.nome) }}</span>
                  <span class="flex shrink-0 items-center gap-1">
                    <Input
                      type="text" inputmode="decimal" class="h-(--comando-sm) w-14 text-right text-xs"
                      :readonly="solaLettura"
                      :aria-label="`Grammi di ${nomeAlimentoLeggibile(riga.nome)}`"
                      :model-value="grammiVisualizzati(riga)" @keydown="bloccaTastoNonNumerico"
                      :aria-invalid="!!erroriGrammi[riga.clientId]"
                      :aria-describedby="erroriGrammi[riga.clientId] ? `errore-grammi-mobile-${riga.clientId}` : undefined"
                      @update:model-value="(v) => onGrammiInput(pasto.clientId, riga.clientId, v)"
                    />
                    <span class="text-xs text-(--fg3)">g</span>
                  </span>
                  <Button
                    v-if="!solaLettura" variant="ghost" size="icon-sm"
                    data-test="sostituisci-alimento"
                    :aria-label="`Sostituisci ${nomeAlimentoLeggibile(riga.nome)}`" title="Sostituisci alimento"
                    @click="apriSostituisci(riga.clientId)"
                  >
                    <ArrowLeftRight :size="14" />
                  </Button>
                  <Button
                    v-if="!solaLettura" variant="rimuovi" size="icon-sm" class="-mr-1.5"
                    aria-label="Rimuovi alimento" title="Rimuovi alimento"
                    @click="rimuoviRiga(pasto.clientId, riga.clientId)"
                  >
                    <X :size="14" />
                  </Button>
                </div>
                <div class="mt-1 flex flex-wrap gap-x-3 text-xs tabular-nums text-(--fg3)">
                  <span class="font-semibold text-(--fg)">{{ Math.round(macroRiga(riga).kcal) }} kcal</span>
                  <span>Prot. {{ Math.round(macroRiga(riga).proteine) }} g</span>
                  <span>Carb. {{ Math.round(macroRiga(riga).carboidrati) }} g</span>
                  <span>Grassi {{ Math.round(macroRiga(riga).grassi) }} g</span>
                  <span>Zucc. {{ Math.round(macroRiga(riga).zuccheri) }} g</span>
                  <span>Fibra {{ Math.round(macroRiga(riga).fibre) }} g</span>
                  <span>Ferro {{ Math.round(macroRiga(riga).ferro) }} mg</span>
                  <span>Calcio {{ Math.round(macroRiga(riga).calcio) }} mg</span>
                </div>
                <p
                  v-if="erroriGrammi[riga.clientId]" :id="`errore-grammi-mobile-${riga.clientId}`"
                  data-errore class="mt-1 text-xs font-medium text-(--danger)"
                >{{ erroriGrammi[riga.clientId] }}</p>
              </li>
            </ul>

            <!-- Tabella Alimenti (card da 704 px in su) -->
            <div v-if="pasto.righe.length" class="hidden @min-[44rem]:block">
              <table class="w-full">
                <thead>
                  <tr class="border-b border-(--div)/50 bg-(--surf)/50">
                    <th class="px-4 pb-1.5 pt-2 text-left text-xs font-medium text-(--fg3)">Alimento</th>
                    <th class="w-20 px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Qtà g</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Kcal</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Prot. g</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Carb. g</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Grassi g</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Zucc. g</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Fibra g</th>
                    <th class="px-2 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Ferro mg</th>
                    <th class="px-4 pb-1.5 pt-2 text-right text-xs font-medium text-(--fg3)">Calcio mg</th>
                    <th class="w-20"></th>
                  </tr>
                </thead>
                <tbody class="divide-y divide-(--div)">
                  <tr v-for="riga in pasto.righe" :key="riga.clientId" class="transition-colors hover:bg-(--soft)/30">
                    <td class="p-2 pl-4 text-xs font-semibold text-(--fg)">{{ nomeAlimentoLeggibile(riga.nome) }}</td>
                    <td class="p-2 text-right">
                      <Input
                        type="text" inputmode="decimal" class="h-(--comando-sm) w-16 text-right text-xs"
                        :aria-label="`Grammi di ${nomeAlimentoLeggibile(riga.nome)}`"
                        :model-value="grammiVisualizzati(riga)" @keydown="bloccaTastoNonNumerico"
                        :aria-invalid="!!erroriGrammi[riga.clientId]"
                        :aria-describedby="erroriGrammi[riga.clientId] ? `errore-grammi-${riga.clientId}` : undefined"
                        @update:model-value="(v) => onGrammiInput(pasto.clientId, riga.clientId, v)"
                      />
                      <p
                        v-if="erroriGrammi[riga.clientId]" :id="`errore-grammi-${riga.clientId}`"
                        data-errore class="mt-1 whitespace-nowrap text-xs font-medium text-(--danger)"
                      >{{ erroriGrammi[riga.clientId] }}</p>
                    </td>
                    <td class="p-2 text-right text-xs font-bold text-(--fg)">{{ Math.round(macroRiga(riga).kcal) }}</td>
                    <td class="p-2 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).proteine) }}</td>
                    <td class="p-2 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).carboidrati) }}</td>
                    <td class="p-2 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).grassi) }}</td>
                    <td class="p-2 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).zuccheri) }}</td>
                    <td class="p-2 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).fibre) }}</td>
                    <td class="p-2 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).ferro) }}</td>
                    <td class="p-2 pr-4 text-right text-xs text-(--fg2)">{{ Math.round(macroRiga(riga).calcio) }}</td>
                    <td class="whitespace-nowrap p-2 text-center pointer-coarse:px-1">
                      <Button
                        v-if="!solaLettura" variant="ghost" size="icon-sm"
                        data-test="sostituisci-alimento"
                        :aria-label="`Sostituisci ${nomeAlimentoLeggibile(riga.nome)}`" title="Sostituisci alimento"
                        @click="apriSostituisci(riga.clientId)"
                      >
                        <ArrowLeftRight :size="14" />
                      </Button>
                      <Button v-if="!solaLettura" variant="rimuovi" size="icon-sm" aria-label="Rimuovi alimento" title="Rimuovi alimento" @click="rimuoviRiga(pasto.clientId, riga.clientId)">
                        <X :size="14" />
                      </Button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <!-- Aggiungi alimento -->
            <div v-if="!solaLettura" class="p-3">
              <button
                data-test="apri-aggiungi-alimento"
                type="button"
                class="inline-flex items-center gap-1.5 rounded-lg border border-dashed border-(--bd2) px-3 py-1.5 pointer-coarse:min-h-10 text-xs font-semibold text-(--fg3) transition-colors hover:border-(--green) hover:text-(--green-d)"
                @click="apriAggiungiAlimento(pasto.clientId)"
              >
                <Plus :size="14" />
                Aggiungi alimento
              </button>
            </div>

            <!-- Note a piè di card -->
            <div class="flex items-center gap-2 border-t border-(--div) bg-(--soft)/40 px-4 py-2">
              <span class="whitespace-nowrap text-xs font-medium text-(--fg3)">Nota:</span>
              <Textarea
                :aria-label="`Nota di ${pasto.nome || 'questo pasto'}`"
                :model-value="pasto.nota ?? ''"
                :maxlength="LIMITI_CAMPI.notaPiano"
                @update:model-value="(v) => (pasto.nota = String(v).trim() ? String(v) : null)"
                rows="1"
                placeholder="Cottura, preferenze, sostituti…"
                class="min-h-0 resize-none border-0 bg-transparent dark:bg-transparent disabled:bg-transparent dark:disabled:bg-transparent p-0 text-xs italic text-(--fg2) shadow-none rounded-sm focus-visible:ring-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ring) focus-visible:outline-solid"
              />
            </div>
          </div>

          <button
            v-if="!solaLettura"
            data-test="aggiungi-pasto"
            type="button"
            class="flex w-full items-center justify-center gap-1.5 rounded-xl border border-dashed border-(--bd2) bg-(--surf) py-3 text-sm font-semibold text-(--fg3) transition-colors hover:border-(--green) hover:text-(--green-d)"
            @click="aggiungiPasto"
          >
            <Plus :size="16" />
            Aggiungi pasto
          </button>
          </fieldset>
      </div>

      <BarraAzioniForm
        v-if="!solaLettura"
        :modificato="modificato"
        :in-corso="salvataggioInCorso"
        etichetta-salva="Salva"
        :salva-disabilitato="!nome.trim()"
        :ultimo-salvataggio="ultimoSalvataggio"
        :solo-chiudi-se-non-modificato="!!piano"
        tipo-salva="button"
        data-test-annulla="annulla-modifiche"
        @annulla="annulla"
        @salva="salva"
      >
        <template v-if="attivabileDallaBarra" #azione>
          <Button type="button" size="lg" class="rounded-xl" data-test="attiva-piano-barra" :disabled="attivazioneInCorso" @click="richiediAttivazione">
            <CircleCheck :size="16" /> Attiva piano
          </Button>
        </template>
      </BarraAzioniForm>
      </template>
    </div>

    <AggiungiAlimentoDialog v-model:open="addModalAperto" @aggiunto="onAlimentoAggiunto" />
    <SostituisciAlimentoDialog
      v-model:open="sostituzioneAperta"
      :riga="rigaDaSostituire ?? null"
      :altre-righe-uguali="altreRigheUguali.length"
      @sostituito="onSostituito"
    />

    <PianoStampa
      v-if="pronto"
      :nome="nome"
      :paziente="nomePazienteVisualizzato"
      :professionista="professionistaStampa"
      :data-inizio="dataInizioEffettiva"
      :data-fine="dataFineInput || null"
      :obiettivo-kcal="obiettivoKcalInput"
      :modalita="modalitaAttiva"
      :pasti="pastiLocali"
      :giorni-macro="giorniMacroLocali"
      :esempi="esempiLocali"
    />

    <PianoNoteSheet
      v-if="piano && statoPagina !== 'BOZZA'"
      v-model:open="noteAperte"
      :piano-id="piano.id"
      :nome-piano="piano.nome"
      :note="note"
      :modificabile="statoPagina === 'ATTIVO' && !pazienteArchiviato"
      @aggiunta="onNotaAggiunta"
      @eliminata="onNotaEliminata"
    />

    <AlertDialog v-model:open="confermaAnnullaAperta">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Uscire senza salvare?</AlertDialogTitle>
          <AlertDialogDescription>Hai delle modifiche non salvate. Se esci ora andranno perse.</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel data-test="conferma-annulla-continua"><Pencil /> Continua a modificare</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-annulla-esci" @click="esciSenzaSalvare">
            <LogOut />
            Esci senza salvare
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="confermaEliminaAperta">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Eliminare questo piano?</AlertDialogTitle>
          <AlertDialogDescription>L'operazione non è reversibile.</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-elimina-piano" variant="destructive" @click="confermaElimina">
            <Trash2 />
            Elimina piano
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="confermaAttivazioneAperta">
      <AlertDialogContent data-test="conferma-attivazione" @close-auto-focus="fuocoAttivazione">
        <AlertDialogHeader>
          <AlertDialogTitle>Attivare questo piano?</AlertDialogTitle>
          <AlertDialogDescription as="div" class="space-y-2">
            <p v-if="pianoAttivoDaConcludere" data-test="avviso-piano-attivo">
              Il piano «{{ pianoAttivoDaConcludere.nome }}» ({{ periodoPiano(pianoAttivoDaConcludere) }}) passerà a Concluso
              e da oggi sarà attivo «{{ nome.trim() || 'Piano alimentare' }}».
            </p>
            <p v-if="avvisoContenuto" data-test="avviso-piano-vuoto">{{ avvisoContenuto }}</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-attiva-piano" @click="confermaAttivazione">
            <CircleCheck />
            Attiva piano
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="confermaCambioModalitaAperta">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Cambiare modalità del piano?</AlertDialogTitle>
          <AlertDialogDescription>
            I dati inseriti in "{{ ETICHETTA_MODALITA[modalitaScelta] }}" non sono collegati alle altre modalità e andranno persi. Continuare?
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel @click="annullaCambioModalita" variant="neutral"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-cambio-modalita" variant="destructive" @click="confermaCambioModalita">
            <Repeat />
            Cambia modalità
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="confermaMacroAperta">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Applicare a tutti i giorni?</AlertDialogTitle>
          <AlertDialogDescription>
            Alcuni giorni hanno già valori o note diversi: verranno sostituiti con quelli di {{ etichettaGiorno.toLowerCase() }}.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-applica-a-tutti" variant="destructive" @click="applicaMacroATuttiIGiorni">
            <CopyCheck />
            Applica e sostituisci
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog :open="copiaPendente !== null" @update:open="(v) => { if (!v) copiaPendente = null }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Copiare il pasto negli altri giorni?</AlertDialogTitle>
          <AlertDialogDescription>
            In alcuni giorni questo pasto ha già degli alimenti: verranno sostituiti con quelli di {{ etichettaGiorno.toLowerCase() }}.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral" @click="copiaPendente = null"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-copia-pasto" variant="destructive" @click="copiaNegliAltriGiorni(copiaPendente!)">
            <Copy />
            Copia e sostituisci
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog :open="rimozionePendente !== null" @update:open="(v) => { if (!v) rimozionePendente = null }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{{ rimozionePendente?.tipo === 'pasto' ? 'Rimuovere questo pasto?' : 'Rimuovere questo esempio?' }}</AlertDialogTitle>
          <AlertDialogDescription>Gli alimenti già inseriti andranno persi. L'operazione non è reversibile.</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel @click="rimozionePendente = null" variant="neutral"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-rimuovi-elemento" variant="destructive" @click="confermaRimozione">
            <Trash2 />
            {{ rimozionePendente?.tipo === 'pasto' ? 'Rimuovi pasto' : 'Rimuovi esempio' }}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </AppShell>
</template>

<style scoped>
@media print {
  :deep(.flex.shrink-0.flex-col.justify-between),
  :deep(header) {
    display: none !important;
  }
}
</style>
