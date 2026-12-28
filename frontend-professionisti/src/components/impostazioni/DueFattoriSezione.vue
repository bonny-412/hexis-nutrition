<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { toast } from 'vue-sonner'
import { useRouter } from 'vue-router'
import { KeyRound, Loader2, MonitorOff, RefreshCw, ShieldCheck, ShieldOff, Smartphone, TriangleAlert } from '@lucide/vue'
import { disattiva, dimenticaDispositivi, rigeneraCodiciRecupero } from '@/api/dueFattori'
import { useAuthStore } from '@/stores/auth'
import { messaggioErroreDueFattori } from '@/utils/erroriDueFattori'
import { portaFuoco } from '@/utils/fuoco'
import { useConfermaUscita } from '@/composables/useConfermaUscita'
import AttivazioneDueFattori from '@/components/impostazioni/AttivazioneDueFattori.vue'
import CodiciRecuperoSalvataggio from '@/components/impostazioni/CodiciRecuperoSalvataggio.vue'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'

// Sezione "Accesso a due fattori" delle Impostazioni (spec §14). Lo stato viene dal profilo (`/auth/me`).
const auth = useAuthStore()
const router = useRouter()
const p = computed(() => auth.professionista)
const attivo = computed(() => p.value?.dueFattoriAttivo === true)
const obbligatorio = computed(() => p.value?.dueFattoriObbligatorio === true)
const rimasti = computed(() => p.value?.codiciRecuperoRimasti ?? 0)
const pochiCodici = computed(() => rimasti.value <= 3)
const attivoDal = computed(() => {
  const iso = p.value?.dueFattoriAttivoDal
  if (!iso) return null
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? null : new Intl.DateTimeFormat('it-IT', { day: 'numeric', month: 'long', year: 'numeric' }).format(d)
})
const testoRimasti = computed(() => {
  if (rimasti.value === 0) return 'Non hai più codici di recupero.'
  return rimasti.value === 1 ? 'Ti resta 1 codice di recupero.' : `Ti restano ${rimasti.value} codici di recupero.`
})

const titolo = ref<HTMLElement | null>(null)
const pulsanteAttiva = ref<{ $el: HTMLElement } | null>(null)
const attivando = ref(false)

/** I passaggi dell'attivazione spariscono: il fuoco va al titolo o, se si è annullato, al pulsante di partenza. */
async function chiudiAttivazione(attivata: boolean) {
  attivando.value = false
  await nextTick()
  portaFuoco(attivata ? titolo.value : pulsanteAttiva.value?.$el)
}

/** Dopo la disattivazione il pulsante che ha aperto la finestra non c'è più. */
function fuocoDopoDisattiva(evento: Event) {
  if (attivo.value) return
  evento.preventDefault()
  portaFuoco(titolo.value)
}

// Solo nello stato iniziale il pulsante sta a destra del testo (da 640 px).
const azioneADestra = computed(() => !attivando.value && !attivo.value)
// Finché i codici di recupero appena generati non sono salvati, lasciare la pagina chiede conferma.
const codiciDaSalvare = ref(false)
const { aperta: confermaUscitaAperta, esciSenzaSalvare } = useConfermaUscita(() => codiciDaSalvare.value)

function esciSenzaCodici() {
  // L'attivazione è già avvenuta sul server: il profilo si rilegge comunque.
  void auth.aggiornaProfilo().catch(() => {})
  esciSenzaSalvare()
}

const inCorso = ref(false)
const errore = ref<string | null>(null)
const codice = ref('')
const password = ref('')
const conRecupero = ref(false)

type Dialogo = 'rigenera' | 'dimentica' | 'disattiva' | null
const dialogo = ref<Dialogo>(null)
const nuoviCodici = ref<string[] | null>(null)

function apri(d: Exclude<Dialogo, null>) {
  codice.value = ''
  password.value = ''
  // Riconfigurare (con l'obbligo) serve di solito dopo aver perso il telefono: si parte dal codice di recupero.
  conRecupero.value = d === 'disattiva' && obbligatorio.value
  errore.value = null
  nuoviCodici.value = null
  dialogo.value = d
}

function chiudi() {
  if (inCorso.value) return
  dialogo.value = null
  nuoviCodici.value = null
}

// Con i nuovi codici a video non si chiude in nessun altro modo che con "Li ho salvati" e "Fatto".
const aggiorna = (aperto: boolean) => { if (!aperto && !nuoviCodici.value) chiudi() }

function fattoRigenera() {
  dialogo.value = null
  nuoviCodici.value = null
}

const normalizza = (v: string) => (conRecupero.value ? v.replace(/[\s-]/g, '') : v.replace(/\s/g, ''))

function erroreCodice(): string | null {
  const v = normalizza(codice.value)
  if (!v) return 'Il codice è obbligatorio.'
  if (conRecupero.value) return /^[A-Za-z0-9]{16}$/.test(v) ? null : 'Il codice di recupero ha 16 caratteri.'
  return /^\d{6}$/.test(v) ? null : 'Il codice ha 6 cifre.'
}

// Errore di formato dei campi: compare all'invio e sparisce appena si corregge.
const erroreCampo = ref<{ password?: string; codice?: string }>({})
function validaCampi(conPassword: boolean): boolean {
  erroreCampo.value = {
    ...(conPassword && !password.value ? { password: 'La password è obbligatoria.' } : {}),
    ...(erroreCodice() ? { codice: erroreCodice()! } : {}),
  }
  return Object.keys(erroreCampo.value).length === 0
}
function onCodice(v: string | number) {
  codice.value = conRecupero.value ? String(v) : normalizza(String(v))
  errore.value = null
  if (erroreCampo.value.codice) erroreCampo.value = { ...erroreCampo.value, codice: erroreCodice() ?? undefined }
}
function onPassword(v: string | number) {
  password.value = String(v)
  errore.value = null
  if (erroreCampo.value.password) erroreCampo.value = { ...erroreCampo.value, password: password.value ? undefined : 'La password è obbligatoria.' }
}
function cambiaModo() {
  conRecupero.value = !conRecupero.value
  codice.value = ''
  errore.value = null
  erroreCampo.value = {}
}

const messaggio = messaggioErroreDueFattori

async function rigenera() {
  if (inCorso.value || !validaCampi(false)) return
  inCorso.value = true
  errore.value = null
  try {
    nuoviCodici.value = (await rigeneraCodiciRecupero(normalizza(codice.value))).codiciRecupero
    await auth.aggiornaProfilo().catch(() => {})
  } catch (e) {
    errore.value = messaggio(e, 'Il codice non è corretto.')
  } finally {
    inCorso.value = false
  }
}

async function dimentica() {
  if (inCorso.value) return
  inCorso.value = true
  try {
    await dimenticaDispositivi()
    toast.success('Dispositivi dimenticati: al prossimo accesso verrà chiesto il codice.')
    dialogo.value = null
  } catch (e) {
    errore.value = messaggio(e, 'Non è stato possibile dimenticare i dispositivi.')
  } finally {
    inCorso.value = false
  }
}

async function disattivaDueFattori() {
  if (inCorso.value || !validaCampi(true)) return
  inCorso.value = true
  errore.value = null
  try {
    const v = normalizza(codice.value)
    const r = await disattiva({ password: password.value, ...(conRecupero.value ? { codiceRecupero: v } : { codice: v }) })
    if (r?.token) {
      // Riconfigurazione (obbligo): le altre sessioni sono chiuse e questa riceve il nuovo token. Si decide dalla
      // risposta, non dal profilo locale. Prima token e stato locale, poi subito alla pagina che collega la nuova
      // app; il profilo si rilegge in background, così la sezione non mostra per un attimo "non attivo".
      auth.sostituisciToken(r.token)
      auth.segnaDueFattoriDisattivo()
      dialogo.value = null
      await router.push('/configura-accesso')
      void auth.aggiornaProfilo().catch(() => {})
    } else {
      await auth.aggiornaProfilo().catch(() => {})
      toast.success('Accesso a due fattori disattivato')
      dialogo.value = null
    }
  } catch (e) {
    errore.value = messaggio(e, 'La password o il codice non sono corretti.')
  } finally {
    inCorso.value = false
  }
}
</script>

<template>
  <Card v-if="p?.dueFattoriDisponibile" data-test="due-fattori-sezione" class="bg-(--surf) shadow-none ring-(--bd)" :class="{ 'sm:flex-row sm:items-center': azioneADestra }">
    <CardHeader :class="{ 'sm:flex-1': azioneADestra }">
      <div class="flex items-start gap-3.5">
        <span class="flex size-10 flex-none items-center justify-center rounded-xl bg-(--mint) text-(--green-d)" aria-hidden="true">
          <ShieldCheck :size="20" :stroke-width="1.8" />
        </span>
        <div class="min-w-0">
          <CardTitle class="font-heading font-semibold text-xl text-(--fg)">
            <h2 ref="titolo">Accesso a due fattori</h2>
          </CardTitle>
          <CardDescription class="mt-1 max-w-xl text-(--fg3)">
            Oltre alla password, all'accesso serve un codice generato da un'app di autenticazione sul tuo telefono.
            Se qualcuno scopre la password, non può entrare nello studio.
          </CardDescription>
        </div>
      </div>
    </CardHeader>

    <CardContent>
      <AttivazioneDueFattori
        v-if="attivando"
        :obbligatoria="obbligatorio"
        @attivato="chiudiAttivazione(true)"
        @annulla="chiudiAttivazione(false)"
        @codici-da-salvare="codiciDaSalvare = $event"
      />

      <div v-else-if="!attivo" class="flex flex-col items-start gap-2 sm:items-end">
        <Button ref="pulsanteAttiva" type="button" data-test="due-fattori-attiva" @click="attivando = true"><ShieldCheck /> Attiva</Button>
        <p v-if="obbligatorio" class="text-xs text-(--fg3)">Il tuo account richiede l'accesso a due fattori.</p>
      </div>

      <div v-else class="flex flex-col gap-4" data-test="due-fattori-attivo">
        <div class="text-sm">
          <p class="flex items-center gap-2 font-medium text-(--fg)">
            <span class="size-2 flex-none rounded-full bg-(--green)" aria-hidden="true"></span>
            <span data-test="due-fattori-dal">{{ attivoDal ? `Attivo dal ${attivoDal}` : 'Attivo' }}</span>
          </p>
          <p class="mt-1 pl-4 text-(--fg3)" data-test="due-fattori-rimasti">{{ testoRimasti }}</p>
        </div>

        <Alert v-if="pochiCodici" variant="warning" role="status" data-test="due-fattori-pochi-codici">
          <TriangleAlert aria-hidden="true" />
          <AlertTitle>{{ rimasti === 0 ? 'Non hai più codici di recupero' : 'Hai pochi codici di recupero' }}</AlertTitle>
          <AlertDescription>Se perdi il telefono non potresti entrare. Rigenera i codici e conservali in un posto sicuro.</AlertDescription>
        </Alert>

        <div class="flex flex-wrap gap-2">
          <Button type="button" variant="neutral" data-test="due-fattori-rigenera" @click="apri('rigenera')">
            <RefreshCw /> Rigenera i codici di recupero
          </Button>
          <Button type="button" variant="neutral" data-test="due-fattori-dimentica" @click="apri('dimentica')">
            <MonitorOff /> Dimentica tutti i dispositivi
          </Button>
          <Button type="button" variant="neutral" data-test="due-fattori-disattiva" @click="apri('disattiva')">
            <Smartphone v-if="obbligatorio" /><ShieldOff v-else /> {{ obbligatorio ? 'Riconfigura' : 'Disattiva' }}
          </Button>
        </div>
      </div>
    </CardContent>

    <!-- Rigenerare i codici: serve un codice dell'app, e i vecchi smettono di valere. -->
    <AlertDialog :open="dialogo === 'rigenera'" @update:open="aggiorna">
      <AlertDialogContent data-test="due-fattori-dialogo-rigenera" class="sm:max-w-xl" @escape-key-down="(e: KeyboardEvent) => { if (nuoviCodici) e.preventDefault() }">
        <template v-if="nuoviCodici">
          <AlertDialogHeader>
            <AlertDialogTitle>Nuovi codici di recupero</AlertDialogTitle>
            <AlertDialogDescription>I codici di prima non valgono più.</AlertDialogDescription>
          </AlertDialogHeader>
          <CodiciRecuperoSalvataggio :codici="nuoviCodici" intro="Conservali in un posto sicuro." @fatto="fattoRigenera" />
        </template>
        <form v-else class="space-y-4" novalidate @submit.prevent="rigenera">
          <AlertDialogHeader>
            <AlertDialogTitle>Rigenerare i codici di recupero?</AlertDialogTitle>
            <AlertDialogDescription>I codici attuali smetteranno di valere. Per confermare scrivi il codice dell'app di autenticazione.</AlertDialogDescription>
          </AlertDialogHeader>
          <div class="space-y-1.5">
            <Label for="rig-codice" class="text-[13px] font-medium text-(--fg3)">Codice dell'app di autenticazione</Label>
            <Input
              id="rig-codice" data-test="rig-codice" type="text" inputmode="numeric" autocomplete="one-time-code" :maxlength="12"
              placeholder="000 000" spellcheck="false" :model-value="codice" :aria-invalid="!!(erroreCampo.codice || errore)"
              class="h-11 w-full max-w-48 rounded-xl text-center tracking-[0.3em] tabular-nums" @update:model-value="onCodice"
            />
            <p v-if="erroreCampo.codice || errore" data-test="due-fattori-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ erroreCampo.codice ?? errore }}</p>
          </div>
          <AlertDialogFooter>
            <!-- Button e non AlertDialogCancel, che prenderebbe il fuoco all'apertura: qui si parte dal primo campo. -->
            <Button type="button" variant="neutral" :disabled="inCorso" @click="chiudi">Indietro</Button>
            <Button type="submit" :disabled="inCorso" data-test="rig-conferma">
              <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" /><RefreshCw v-else /> Rigenera
            </Button>
          </AlertDialogFooter>
        </form>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog :open="dialogo === 'dimentica'" @update:open="aggiorna">
      <AlertDialogContent data-test="due-fattori-dialogo-dimentica">
        <AlertDialogHeader>
          <AlertDialogTitle>Dimenticare tutti i dispositivi?</AlertDialogTitle>
          <AlertDialogDescription>Su ogni dispositivo che avevi ricordato, al prossimo accesso verrà chiesto di nuovo il codice.</AlertDialogDescription>
        </AlertDialogHeader>
        <p v-if="errore" data-test="due-fattori-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ errore }}</p>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral" :disabled="inCorso">Indietro</AlertDialogCancel>
          <!-- Button e non AlertDialogAction: quest'ultimo chiude il dialog prima del click, e un errore non si vedrebbe. -->
          <Button type="button" :disabled="inCorso" data-test="dimentica-conferma" @click="dimentica">
            <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" /><MonitorOff v-else /> Dimentica
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog :open="dialogo === 'disattiva'" @update:open="aggiorna">
      <AlertDialogContent data-test="due-fattori-dialogo-disattiva" @close-auto-focus="fuocoDopoDisattiva">
        <form class="space-y-4" novalidate @submit.prevent="disattivaDueFattori">
          <AlertDialogHeader>
            <AlertDialogTitle>{{ obbligatorio ? 'Riconfigurare l\'accesso a due fattori?' : 'Disattivare l\'accesso a due fattori?' }}</AlertDialogTitle>
            <AlertDialogDescription data-test="dis-descrizione">
              {{ obbligatorio
                ? 'Serve se hai perso il telefono o cambi app. La configurazione attuale e i codici di recupero smettono di valere e gli altri dispositivi vengono scollegati; subito dopo colleghi la nuova app.'
                : 'L\'account tornerà protetto dalla sola password. Per confermare servono la password e un codice.' }}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <div class="space-y-1.5">
            <Label for="dis-password" class="text-[13px] font-medium text-(--fg3)">Password</Label>
            <Input
              id="dis-password" data-test="dis-password" type="password" autocomplete="current-password" :model-value="password"
              :aria-invalid="!!erroreCampo.password" class="h-11 w-full rounded-xl" @update:model-value="onPassword"
            />
            <p v-if="erroreCampo.password" role="alert" class="text-xs font-medium text-(--danger)">{{ erroreCampo.password }}</p>
          </div>
          <div class="space-y-1.5">
            <Label for="dis-codice" class="text-[13px] font-medium text-(--fg3)">{{ conRecupero ? 'Codice di recupero' : 'Codice dell\'app di autenticazione' }}</Label>
            <Input
              id="dis-codice" data-test="dis-codice" type="text" :inputmode="conRecupero ? 'text' : 'numeric'" autocomplete="one-time-code"
              :maxlength="conRecupero ? 19 : 12" :placeholder="conRecupero ? 'XXXX-XXXX-XXXX-XXXX' : '000 000'" spellcheck="false"
              :model-value="codice" :aria-invalid="!!erroreCampo.codice"
              :class="['h-11 w-full rounded-xl tabular-nums', conRecupero ? 'uppercase tracking-widest' : 'max-w-48 text-center tracking-[0.3em]']"
              @update:model-value="onCodice"
            />
            <p v-if="erroreCampo.codice" role="alert" class="text-xs font-medium text-(--danger)">{{ erroreCampo.codice }}</p>
            <Button type="button" variant="link" size="sm" class="h-auto p-0 text-xs font-semibold text-(--green) hover:text-(--green-d)" data-test="dis-modo" @click="cambiaModo">
              {{ conRecupero ? 'Usa il codice dell\'app' : 'Usa un codice di recupero' }}
            </Button>
          </div>
          <p v-if="errore" data-test="due-fattori-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ errore }}</p>
          <AlertDialogFooter>
            <!-- Button e non AlertDialogCancel, che prenderebbe il fuoco all'apertura: qui si parte dal primo campo. -->
            <Button type="button" variant="neutral" :disabled="inCorso" @click="chiudi">Indietro</Button>
            <Button type="submit" :variant="obbligatorio ? 'default' : 'destructive'" :disabled="inCorso" data-test="dis-conferma">
              <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" /><KeyRound v-else /> {{ obbligatorio ? 'Riconfigura' : 'Disattiva' }}
            </Button>
          </AlertDialogFooter>
        </form>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="confermaUscitaAperta">
      <AlertDialogContent data-test="due-fattori-conferma-uscita">
        <AlertDialogHeader>
          <AlertDialogTitle>Uscire senza aver salvato i codici?</AlertDialogTitle>
          <AlertDialogDescription>
            L'accesso a due fattori è già attivo, ma i codici di recupero non verranno mostrati di nuovo. Potrai rigenerarli dalle Impostazioni.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral">Resta qui</AlertDialogCancel>
          <AlertDialogAction data-test="due-fattori-esci-senza-salvare" @click="esciSenzaCodici">Esci</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </Card>
</template>
