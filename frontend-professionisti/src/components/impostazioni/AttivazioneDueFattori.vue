<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import QRCode from 'qrcode'
import { Loader2 } from '@lucide/vue'
import { ApiError } from '@/api/client'
import { avviaAttivazione, confermaAttivazione } from '@/api/dueFattori'
import { useAuthStore } from '@/stores/auth'
import { MSG_SFIDA_SCADUTA, messaggioErroreDueFattori } from '@/utils/erroriDueFattori'
import CodiciRecuperoSalvataggio from '@/components/impostazioni/CodiciRecuperoSalvataggio.vue'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'

// Attivazione dell'accesso a due fattori (spec §7): password, QR e segreto, primo codice, codici di recupero.
// Il token nuovo si salva appena il codice è confermato (il vecchio non vale più); `attivato` esce solo dopo
// "Fatto", cioè quando i codici di recupero sono stati salvati.
const props = defineProps<{ obbligatoria: boolean }>()
const emit = defineEmits<{
  attivato: []
  /** Solo se l'attivazione non è obbligatoria: si rinuncia prima di cominciare. */
  annulla: []
  /** true mentre si mostrano i codici di recupero, finché non sono salvati ("Fatto"): chi ospita può chiedere conferma prima di uscire. */
  codiciDaSalvare: [valore: boolean]
}>()

const auth = useAuthStore()

type Passo = 'password' | 'qr' | 'codici'
const passo = ref<Passo>('password')

const password = ref('')
const codice = ref('')
const segreto = ref('')
const qr = ref('')
const codiciRecupero = ref<string[]>([])
const inCorso = ref(false)
const erroreCampo = ref<string | null>(null)
const erroreServer = ref<string | null>(null)
const avviso = ref<string | null>(null)
const campoPassword = ref<{ $el: HTMLElement } | null>(null)
const campoCodice = ref<{ $el: HTMLElement } | null>(null)

const messaggioMostrato = computed(() => erroreCampo.value ?? erroreServer.value)
/** Il segreto a gruppi di 4 caratteri, per ricopiarlo a mano senza perdere il segno. */
const segretoLeggibile = computed(() => segreto.value.replace(/\s+/g, '').replace(/(.{4})(?=.)/g, '$1 '))

const normalizzaCodice = (v: string) => v.replace(/\s/g, '')

function focalizza(campo: typeof campoPassword) {
  void nextTick(() => campo.value?.$el?.focus())
}

function onPassword(v: string | number) {
  password.value = String(v)
  erroreServer.value = null
  avviso.value = null
  if (erroreCampo.value) erroreCampo.value = password.value ? null : 'La password è obbligatoria.'
}

function onCodice(v: string | number) {
  codice.value = normalizzaCodice(String(v))
  erroreServer.value = null
  if (erroreCampo.value) erroreCampo.value = validaCodice(codice.value)
}

function validaCodice(v: string): string | null {
  if (!v) return 'Il codice è obbligatorio.'
  return /^\d{6}$/.test(v) ? null : 'Il codice ha 6 cifre.'
}

async function inviaPassword() {
  if (inCorso.value) return
  erroreCampo.value = password.value ? null : 'La password è obbligatoria.'
  erroreServer.value = null
  if (erroreCampo.value) return
  inCorso.value = true
  try {
    const r = await avviaAttivazione(password.value)
    segreto.value = r.segreto
    qr.value = await QRCode.toDataURL(r.uri, { margin: 1, width: 360, errorCorrectionLevel: 'M' })
    password.value = ''
    avviso.value = null
    codice.value = ''
    passo.value = 'qr'
    focalizza(campoCodice)
  } catch (e) {
    erroreServer.value = messaggioErroreDueFattori(e, 'Password non corretta.')
    focalizza(campoPassword)
  } finally {
    inCorso.value = false
  }
}

function ricominciaDallaPassword(messaggio: string) {
  segreto.value = ''
  qr.value = ''
  codice.value = ''
  erroreCampo.value = null
  erroreServer.value = null
  avviso.value = messaggio
  passo.value = 'password'
  focalizza(campoPassword)
}

async function inviaCodice() {
  if (inCorso.value) return
  erroreCampo.value = validaCodice(codice.value)
  erroreServer.value = null
  if (erroreCampo.value) return
  inCorso.value = true
  try {
    const r = await confermaAttivazione(codice.value)
    auth.sostituisciToken(r.token)
    // Subito, senza aspettare `aggiornaProfilo`: se quella fallisce la guardia non deve rimandare a /configura-accesso.
    auth.segnaDueFattoriAttivo()
    codiciRecupero.value = r.codiciRecupero
    segreto.value = ''
    qr.value = ''
    passo.value = 'codici'
  } catch (e) {
    // 410: attivazione scaduta o 5 codici sbagliati, si riparte dalla password.
    if (e instanceof ApiError && e.status === 410) ricominciaDallaPassword(MSG_SFIDA_SCADUTA)
    else {
      erroreServer.value = messaggioErroreDueFattori(e, 'Il codice non è corretto.')
      focalizza(campoCodice)
    }
  } finally {
    inCorso.value = false
  }
}

async function fatto() {
  if (inCorso.value) return
  inCorso.value = true
  try {
    await auth.aggiornaProfilo()
  } catch {
    // Lo stato si rilegge al prossimo caricamento: i codici sono già stati salvati, non si blocca la chiusura.
  } finally {
    inCorso.value = false
  }
  emit('codiciDaSalvare', false)
  emit('attivato')
}

watch(passo, (p) => emit('codiciDaSalvare', p === 'codici'))

onMounted(() => focalizza(campoPassword))
</script>

<template>
  <div class="@container" data-test="attivazione-due-fattori">
    <form v-if="passo === 'password'" class="space-y-4" novalidate data-test="att-form-password" @submit.prevent="inviaPassword">
      <!-- Fuori dall'obbligo la sezione di Impostazioni spiega già cos'è: niente doppione. -->
      <p v-if="props.obbligatoria" class="text-sm text-(--fg2)">
        Per proteggere i dati dei tuoi pazienti, prima di proseguire devi attivare l'accesso a due fattori. Ti servirà un'app di autenticazione sul telefono.
      </p>
      <div class="space-y-1.5" :class="{ 'max-w-sm': !props.obbligatoria }">
        <Label for="att-password" class="text-[13px] font-medium text-(--fg3)">Per cominciare, conferma la tua password</Label>
        <Input
          id="att-password"
          ref="campoPassword"
          data-test="att-password"
          type="password"
          autocomplete="current-password"
          :model-value="password"
          :aria-invalid="!!messaggioMostrato"
          :aria-describedby="messaggioMostrato ? 'att-errore' : undefined"
          class="h-11 w-full rounded-xl"
          @update:model-value="onPassword"
        />
        <p v-if="messaggioMostrato" id="att-errore" data-test="att-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ messaggioMostrato }}</p>
        <p v-else-if="avviso" data-test="att-avviso" role="status" class="text-xs font-medium text-(--warn-fg)">{{ avviso }}</p>
      </div>
      <div class="flex flex-wrap gap-2">
        <Button type="submit" :disabled="inCorso" data-test="att-password-invia">
          <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
          {{ inCorso ? 'Verifica in corso…' : 'Continua' }}
        </Button>
        <Button v-if="!props.obbligatoria" type="button" variant="neutral" :disabled="inCorso" data-test="att-annulla" @click="emit('annulla')">
          Annulla
        </Button>
      </div>
    </form>

    <form v-else-if="passo === 'qr'" class="space-y-5" novalidate data-test="att-form-codice" @submit.prevent="inviaCodice">
      <div class="flex flex-col gap-5 @md:flex-row @md:items-start">
        <!-- Il QR sta su fondo bianco anche nel tema scuro: i lettori hanno bisogno del contrasto e del bordo chiaro. -->
        <img
          :src="qr"
          alt="Codice QR da inquadrare con l'app di autenticazione"
          data-test="att-qr"
          class="size-44 flex-none self-center rounded-xl bg-white p-1.5 ring-1 ring-(--bd) @md:self-start"
        />
        <ol class="min-w-0 space-y-3 text-sm text-(--fg2)">
          <li>Apri l'app di autenticazione e inquadra il codice QR.</li>
          <li>
            Se non puoi inquadrarlo, inserisci questa chiave a mano:
            <span class="mt-1 block break-all font-mono text-[15px] font-medium tracking-wider text-(--fg)" data-test="att-segreto">{{ segretoLeggibile }}</span>
          </li>
          <li>Scrivi qui sotto il codice di 6 cifre che l'app mostra.</li>
        </ol>
      </div>
      <div class="space-y-1.5">
        <Label for="att-codice" class="text-[13px] font-medium text-(--fg3)">Codice dell'app di autenticazione</Label>
        <Input
          id="att-codice"
          ref="campoCodice"
          data-test="att-codice"
          type="text"
          inputmode="numeric"
          autocomplete="one-time-code"
          :maxlength="12"
          placeholder="000 000"
          spellcheck="false"
          :model-value="codice"
          :aria-invalid="!!messaggioMostrato"
          :aria-describedby="messaggioMostrato ? 'att-errore' : undefined"
          class="h-12 w-full max-w-48 rounded-xl text-center text-xl tracking-[0.35em] tabular-nums"
          @update:model-value="onCodice"
        />
        <p v-if="messaggioMostrato" id="att-errore" data-test="att-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ messaggioMostrato }}</p>
      </div>
      <div class="flex flex-wrap gap-2">
        <Button type="submit" :disabled="inCorso" data-test="att-codice-conferma">
          <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
          {{ inCorso ? 'Verifica in corso…' : 'Attiva' }}
        </Button>
        <Button type="button" variant="neutral" :disabled="inCorso" data-test="att-indietro" @click="ricominciaDallaPassword('')">
          Indietro
        </Button>
      </div>
    </form>

    <CodiciRecuperoSalvataggio v-else :codici="codiciRecupero" :in-corso="inCorso" @fatto="fatto" />
  </div>
</template>
