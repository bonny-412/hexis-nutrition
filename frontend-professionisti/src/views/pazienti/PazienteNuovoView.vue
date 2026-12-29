<script setup lang="ts">
import { LIMITI_CAMPI } from '@/config/limitiCampi'
import ContatoreCaratteri from '@/components/form/ContatoreCaratteri.vue'
import GruppoCampi from '@/components/form/GruppoCampi.vue'
import { useConfermaUscita } from '@/composables/useConfermaUscita'
import { scorriAlPrimoErrore } from '@/utils/form'
import { nextTick, ref, type Ref } from 'vue'
import type { AcceptableValue } from 'reka-ui'
import { useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import AppShell from '@/components/AppShell.vue'
import DatiVisitaForm from '@/components/pazienti/DatiVisitaForm.vue'
import BarraAzioniForm from '@/components/form/BarraAzioniForm.vue'
import { aggiorna, aggiornaVisita, crea, creaVisita, visite, type Paziente } from '@/api/pazienti'
import { creazioneRipetibile } from '@/utils/creazioneRipetibile'
import { messaggioErroreSalvataggio } from '@/utils/erroreSalvataggio'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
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
import { ArrowLeft, LogOut, Pencil } from '@lucide/vue'

// Import di tutti i filtri, regex e validatori dal file esterno
import {
  filtraNome,
  filtraSoloCifre,
  filtraEmail,
  filtraCodiceFiscale,
  capitalizzaPrimaLettera,
  erroreNome,
  erroreCognome,
  erroreEmail,
  erroreTelefono,
  erroreCellulare,
  erroreDataNascita,
  DATA_NASCITA_MIN,
  erroreSesso,
  erroreCodiceFiscale,
} from '@/utils/validators'
import { testoEta } from '@/utils/data'
import { oggiIso } from '@/utils/agenda'

// --- STATO DEL FORM ---
const nome = ref('')
const cognome = ref('')
const codiceFiscale = ref('')
const sesso = ref('')
const email = ref('')
const telefono = ref('')
const cellulare = ref('')
const dataNascita = ref('')
const dataNascitaNonValida = ref(false)
const lavoro = ref('')
const medicoRiferimento = ref('')
const stileDiVita = ref<'' | 'SEDENTARIO' | 'POCO_ATTIVO' | 'ATTIVO' | 'MOLTO_ATTIVO' | 'ESTREMAMENTE_ATTIVO'>('')
const note = ref('')
const trattamenti = ref('')

const datiVisitaForm = ref<InstanceType<typeof DatiVisitaForm>>()

const inCorso = ref(false)
// Una per tutta la pagina: un nuovo tentativo dopo una risposta persa non crea un secondo paziente.
const creazione = creazioneRipetibile<Paziente>()
const errori = ref<Record<string, string>>({})

const router = useRouter()

const VALORE_SELEZIONA = '__seleziona__'

// --- GESTIONE FILTRI SU INPUT (LOGICA VUE UI) ---
const MARCATORE_INVISIBILE = '​'

function pulisciErroreSeCorretto(chiave: string, valida: (valore: string) => string | undefined, valore: string) {
  if (errori.value[chiave] && !valida(valore)) {
    const nuovi = { ...errori.value }
    delete nuovi[chiave]
    errori.value = nuovi
  }
}

function conFiltro(
  rif: Ref<string>,
  filtro: (valore: string) => string,
  chiave?: string,
  valida?: (valore: string) => string | undefined,
) {
  return async (valore: string | number) => {
    const filtrato = filtro(String(valore))
    if (filtrato === rif.value) {
      rif.value = `${filtrato}${MARCATORE_INVISIBILE}`
      await nextTick()
    }
    rif.value = filtrato
    if (chiave && valida) pulisciErroreSeCorretto(chiave, valida, filtrato)
  }
}

// Handlers specifici
const onNomeInput = conFiltro(nome, filtraNome, 'nome', erroreNome)
const onCognomeInput = conFiltro(cognome, filtraNome, 'cognome', erroreCognome)
const onCodiceFiscaleInput = conFiltro(codiceFiscale, filtraCodiceFiscale, 'codiceFiscale', erroreCodiceFiscale)
const onEmailInput = conFiltro(email, filtraEmail, 'email', erroreEmail)
const onTelefonoInput = conFiltro(telefono, (v) => filtraSoloCifre(v, 10), 'telefono', erroreTelefono)
const onCellulareInput = conFiltro(cellulare, (v) => filtraSoloCifre(v, 10), 'cellulare', erroreCellulare)
const onLavoroInput = conFiltro(lavoro, capitalizzaPrimaLettera)
const onMedicoRiferimentoInput = conFiltro(medicoRiferimento, capitalizzaPrimaLettera)

function onDataNascitaChange(valore: string) {
  dataNascita.value = valore
  pulisciErroreSeCorretto('dataNascita', (v) => erroreDataNascita(v, dataNascitaNonValida.value), valore)
}

function controllaDataNascita() {
  const errore = erroreDataNascita(dataNascita.value, dataNascitaNonValida.value)
  if (errore) errori.value = { ...errori.value, dataNascita: errore }
}

function onSessoChange(valore: AcceptableValue) {
  sesso.value = valore as string
  pulisciErroreSeCorretto('sesso', erroreSesso, valore as string)
}

function onStileDiVitaChange(valore: AcceptableValue) {
  stileDiVita.value = valore === VALORE_SELEZIONA ? '' : (valore as typeof stileDiVita.value)
}

// --- ANNULLA ---
function formValorizzata(): boolean {
  return (
    nome.value !== '' ||
    cognome.value !== '' ||
    codiceFiscale.value !== '' ||
    sesso.value !== '' ||
    email.value !== '' ||
    telefono.value !== '' ||
    cellulare.value !== '' ||
    dataNascita.value !== '' ||
    dataNascitaNonValida.value ||
    lavoro.value !== '' ||
    medicoRiferimento.value !== '' ||
    stileDiVita.value !== '' ||
    note.value !== '' ||
    trattamenti.value !== '' ||
    (datiVisitaForm.value?.valorizzato() ?? false)
  )
}

function tornaIndietro() {
  if (router.options.history.state.back) {
    router.back()
  } else {
    router.push('/pazienti')
  }
}

// "Uscire senza salvare?" su ogni uscita dalla pagina, sidebar compresa (bug 13 del collaudo).
const {
  aperta: mostraConfermaAnnulla,
  chiedi: chiediUscita,
  esciSenzaSalvare,
  consentiUscita,
} = useConfermaUscita(() => formValorizzata())

/** "Annulla": esce subito se non è stato cambiato nulla, altrimenti chiede conferma. */
function onAnnullaClick() {
  chiediUscita(tornaIndietro)
}

// --- VALIDAZIONE E SUBMIT ---
function validaCampi(): boolean {
  const nuoviErrori: Record<string, string> = {}

  const assegna = (chiave: string, messaggio: string | undefined) => {
    if (messaggio) nuoviErrori[chiave] = messaggio
  }

  assegna('nome', erroreNome(nome.value))
  assegna('cognome', erroreCognome(cognome.value))
  assegna('codiceFiscale', erroreCodiceFiscale(codiceFiscale.value))
  assegna('email', erroreEmail(email.value))
  assegna('telefono', erroreTelefono(telefono.value))
  assegna('cellulare', erroreCellulare(cellulare.value))
  assegna('dataNascita', erroreDataNascita(dataNascita.value, dataNascitaNonValida.value))
  assegna('sesso', erroreSesso(sesso.value))

  errori.value = nuoviErrori

  return Object.keys(nuoviErrori).length === 0
}

async function onSubmit() {
  if (inCorso.value) return
  const campiValidi = validaCampi()
  const visitaValida = datiVisitaForm.value?.valida() ?? false
  if (!campiValidi || !visitaValida) {
    scorriAlPrimoErrore()
    return
  }
  if (!(await datiVisitaForm.value!.confermaPersona())) return

  inCorso.value = true
  try {
    const anagrafica = {
      nome: nome.value,
      cognome: cognome.value,
      codiceFiscale: codiceFiscale.value,
      email: email.value,
      telefono: telefono.value || undefined,
      cellulare: cellulare.value || undefined,
      dataNascita: dataNascita.value,
      sesso: sesso.value as 'M' | 'F' | 'ALTRO',
      lavoro: lavoro.value || undefined,
      medicoRiferimento: medicoRiferimento.value || undefined,
      stileDiVita: stileDiVita.value || undefined,
      note: note.value || undefined,
      trattamenti: trattamenti.value || undefined,
    }
    const visita = datiVisitaForm.value!.ottieniDati()
    const paziente = await creazione.salva(
      (chiave) => crea({ ...anagrafica, visita }, chiave),
      async ({ id }) => {
        const corretto = await aggiorna(id, anagrafica)
        // Appena creato il paziente ha solo la prima visita, nata insieme a lui.
        const [prima] = await visite(id)
        if (prima) await aggiornaVisita(id, prima.id, visita)
        else await creaVisita(id, visita)
        return corretto
      },
    )
    toast.success('Paziente creato.')
    consentiUscita()
    router.push(`/pazienti/${paziente.id}`)
  } catch (errore) {
    toast.error(messaggioErroreSalvataggio(errore, 'Non è stato possibile creare il paziente. Controlla i dati e riprova.'))
  } finally {
    inCorso.value = false
  }
}
</script>

<template>
  <AppShell>
    <div class="mb-6">
      <Button as-child variant="ghost-primary" size="sm" class="group -ml-2.5 mb-2 font-semibold">
        <router-link to="/pazienti">
          <ArrowLeft aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:-translate-x-0.5" />
          Torna alla lista pazienti
        </router-link>
      </Button>
      <h1 class="font-heading text-3xl text-(--fg)">Nuovo paziente</h1>
      <p class="mt-1 text-sm text-(--fg3)">I campi con l'asterisco sono obbligatori.</p>
    </div>

    <form class="space-y-6" @submit.prevent="onSubmit">
      <div class="@container rounded-2xl border border-(--bd) bg-(--surf) p-5">
        <GruppoCampi titolo="Chi è">
          <div class="flex flex-col gap-1.5">
            <Label for="nome" class="text-[13px] font-medium text-(--fg2)">Nome*</Label>
            <Input id="nome" :model-value="nome" @update:model-value="onNomeInput" type="text" :aria-invalid="!!errori.nome" :aria-describedby="errori.nome ? 'nuovo-paziente-errore-nome' : undefined" placeholder="Es. Mario" :maxlength="LIMITI_CAMPI.nomePersona" />
            <p id="nuovo-paziente-errore-nome" v-if="errori.nome" class="text-xs font-medium text-(--danger)">{{ errori.nome }}</p>
            <ContatoreCaratteri :valore="nome" :max="LIMITI_CAMPI.nomePersona" />
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="cognome" class="text-[13px] font-medium text-(--fg2)">Cognome*</Label>
            <Input id="cognome" :model-value="cognome" @update:model-value="onCognomeInput" type="text" :aria-invalid="!!errori.cognome" :aria-describedby="errori.cognome ? 'nuovo-paziente-errore-cognome' : undefined" placeholder="Es. Rossi" :maxlength="LIMITI_CAMPI.nomePersona" />
            <p id="nuovo-paziente-errore-cognome" v-if="errori.cognome" class="text-xs font-medium text-(--danger)">{{ errori.cognome }}</p>
            <ContatoreCaratteri :valore="cognome" :max="LIMITI_CAMPI.nomePersona" />
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="data-nascita" class="text-[13px] font-medium text-(--fg2)">Data di nascita*</Label>
            <DatePicker id="data-nascita" digitabile :min="DATA_NASCITA_MIN" :max="oggiIso()" v-model:non-valido="dataNascitaNonValida" :model-value="dataNascita" :aria-invalid="!!errori.dataNascita" :aria-describedby="errori.dataNascita ? 'nuovo-paziente-errore-data-nascita' : undefined" @update:model-value="onDataNascitaChange" @controlla="controllaDataNascita" />
            <p v-if="errori.dataNascita" id="nuovo-paziente-errore-data-nascita" class="text-xs font-medium text-(--danger)">{{ errori.dataNascita }}</p>
            <p id="eta" aria-live="polite" class="min-h-4 text-xs font-semibold text-(--fg)">{{ testoEta(dataNascita) }}</p>
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="sesso" class="text-[13px] font-medium text-(--fg2)">Sesso*</Label>
            <Select :model-value="sesso" @update:model-value="onSessoChange">
              <SelectTrigger id="sesso" class="w-full" :aria-invalid="!!errori.sesso" :aria-describedby="errori.sesso ? 'nuovo-paziente-errore-sesso' : undefined">
                <SelectValue placeholder="Seleziona" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="M">Maschio</SelectItem>
                <SelectItem value="F">Femmina</SelectItem>
                <SelectItem value="ALTRO">Altro</SelectItem>
              </SelectContent>
            </Select>
            <p id="nuovo-paziente-errore-sesso" v-if="errori.sesso" class="text-xs font-medium text-(--danger)">{{ errori.sesso }}</p>
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="codice-fiscale" class="text-[13px] font-medium text-(--fg2)">Codice fiscale*</Label>
            <Input id="codice-fiscale" :model-value="codiceFiscale" @update:model-value="onCodiceFiscaleInput" type="text" :aria-invalid="!!errori.codiceFiscale" :aria-describedby="errori.codiceFiscale ? 'nuovo-paziente-errore-codiceFiscale' : undefined" placeholder="Es. RSSMRA80A01H501U" />
            <p id="nuovo-paziente-errore-codiceFiscale" v-if="errori.codiceFiscale" class="text-xs font-medium text-(--danger)">{{ errori.codiceFiscale }}</p>
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="lavoro" class="text-[13px] font-medium text-(--fg2)">Lavoro</Label>
            <Input id="lavoro" :model-value="lavoro" @update:model-value="onLavoroInput" type="text" placeholder="Es. Impiegato" :maxlength="LIMITI_CAMPI.lavoro" />
            <ContatoreCaratteri :valore="lavoro" :max="LIMITI_CAMPI.lavoro" />
          </div>
        </GruppoCampi>

        <GruppoCampi titolo="Contatti">
          <div class="flex flex-col gap-1.5">
            <Label for="email" class="text-[13px] font-medium text-(--fg2)">Email*</Label>
            <Input id="email" :model-value="email" @update:model-value="onEmailInput" type="text" :aria-invalid="!!errori.email" :aria-describedby="errori.email ? 'nuovo-paziente-errore-email' : undefined" placeholder="Es. mariorossi@gmail.com" :maxlength="LIMITI_CAMPI.email" />
            <p id="nuovo-paziente-errore-email" v-if="errori.email" class="text-xs font-medium text-(--danger)">{{ errori.email }}</p>
            <ContatoreCaratteri :valore="email" :max="LIMITI_CAMPI.email" />
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="cellulare" class="text-[13px] font-medium text-(--fg2)">Cellulare</Label>
            <Input id="cellulare" :model-value="cellulare" @update:model-value="onCellulareInput" type="text" inputmode="numeric" :aria-invalid="!!errori.cellulare" :aria-describedby="errori.cellulare ? 'nuovo-paziente-errore-cellulare' : undefined" placeholder="Es. 3325676543" />
            <p id="nuovo-paziente-errore-cellulare" v-if="errori.cellulare" class="text-xs font-medium text-(--danger)">{{ errori.cellulare }}</p>
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="telefono" class="text-[13px] font-medium text-(--fg2)">Telefono</Label>
            <Input id="telefono" :model-value="telefono" @update:model-value="onTelefonoInput" type="text" inputmode="numeric" :aria-invalid="!!errori.telefono" :aria-describedby="errori.telefono ? 'nuovo-paziente-errore-telefono' : undefined" placeholder="Es. 0212345678" />
            <p id="nuovo-paziente-errore-telefono" v-if="errori.telefono" class="text-xs font-medium text-(--danger)">{{ errori.telefono }}</p>
          </div>
        </GruppoCampi>

        <GruppoCampi titolo="Salute e abitudini">
          <div class="flex flex-col gap-1.5">
            <Label for="stile-di-vita" class="text-[13px] font-medium text-(--fg2)">Livello di attività</Label>
            <Select :model-value="stileDiVita || VALORE_SELEZIONA" @update:model-value="onStileDiVitaChange">
              <SelectTrigger id="stile-di-vita" class="w-full" :class="{ 'text-(--fg3)': !stileDiVita }">
                <SelectValue placeholder="Seleziona" />
              </SelectTrigger>
              <SelectContent>
                <!-- Voce per togliere il valore: "Non indicato" e non "Seleziona", che sembrava un valore già scelto. -->
                <SelectItem :value="VALORE_SELEZIONA">Non indicato</SelectItem>
                <SelectItem value="SEDENTARIO">Sedentario</SelectItem>
                <SelectItem value="POCO_ATTIVO">Poco attivo</SelectItem>
                <SelectItem value="ATTIVO">Attivo</SelectItem>
                <SelectItem value="MOLTO_ATTIVO">Molto attivo</SelectItem>
                <SelectItem value="ESTREMAMENTE_ATTIVO">Estremamente attivo</SelectItem>
              </SelectContent>
            </Select>
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="medico-riferimento" class="text-[13px] font-medium text-(--fg2)">Medico di riferimento</Label>
            <Input id="medico-riferimento" :model-value="medicoRiferimento" @update:model-value="onMedicoRiferimentoInput" type="text" placeholder="Es. Dott. Mario Bianchi" :maxlength="LIMITI_CAMPI.medicoRiferimento" />
            <ContatoreCaratteri :valore="medicoRiferimento" :max="LIMITI_CAMPI.medicoRiferimento" />
          </div>

          <div class="flex flex-col gap-1.5 sm:col-span-2">
            <Label for="note" class="text-[13px] font-medium text-(--fg2)">Storia del paziente</Label>
            <Textarea id="note" v-model="note" placeholder="Es. vive da solo, fuma, beve, è autonomo, allergie, patologie…" :maxlength="LIMITI_CAMPI.notePaziente" />
            <ContatoreCaratteri :valore="note" :max="LIMITI_CAMPI.notePaziente" sempre />
          </div>

          <div class="flex flex-col gap-1.5 sm:col-span-2">
            <Label for="trattamenti" class="text-[13px] font-medium text-(--fg2)">Terapie in corso</Label>
            <Textarea id="trattamenti" v-model="trattamenti" placeholder="Es. terapie farmacologiche in corso, integratori, trattamenti…" :maxlength="LIMITI_CAMPI.trattamenti" />
            <ContatoreCaratteri :valore="trattamenti" :max="LIMITI_CAMPI.trattamenti" sempre />
          </div>
        </GruppoCampi>
      </div>

      <div class="rounded-2xl border border-(--bd) bg-(--surf) p-5">
        <DatiVisitaForm ref="datiVisitaForm" :sesso="sesso" :paziente="{ nome, cognome, dataNascita }" />
      </div>

      <BarraAzioniForm
        :modificato="formValorizzata()"
        :in-corso="inCorso"
        etichetta-salva="Salva paziente"
        @annulla="onAnnullaClick"
      />
    </form>

    <AlertDialog v-model:open="mostraConfermaAnnulla">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Uscire senza salvare?</AlertDialogTitle>
          <AlertDialogDescription>
            Hai inserito dei dati che non sono stati salvati. Se esci ora andranno persi.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel data-test="conferma-annulla-continua"><Pencil /> Continua a compilare</AlertDialogCancel>
          <AlertDialogAction data-test="conferma-annulla-esci" @click="esciSenzaSalvare"><LogOut /> Esci senza salvare</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </AppShell>
</template>
