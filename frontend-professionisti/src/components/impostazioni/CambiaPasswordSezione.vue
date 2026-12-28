<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { toast } from 'vue-sonner'
import { KeyRound, Loader2 } from '@lucide/vue'
import { cambiaPassword } from '@/api/auth'
import { ApiError } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import { messaggioErroreDueFattori } from '@/utils/erroriDueFattori'
import { messaggioDelServer } from '@/utils/messaggioDelServer'
import { erroreConfermaPassword, erroreNuovaPassword } from '@/utils/validators'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'

// Cambio password da sessione valida (spec 2026-12-28). La form sta nella card, non in una finestra: con quattro
// campi su uno schermo stretto non nasce un secondo scorrimento.
const auth = useAuthStore()
const conCodice = computed(() => auth.professionista?.dueFattoriAttivo === true)

const aperta = ref(false)
const inCorso = ref(false)
const passwordAttuale = ref('')
const nuovaPassword = ref('')
const conferma = ref('')
const codice = ref('')
const conRecupero = ref(false)
const errore = ref<string | null>(null)
type Campo = 'attuale' | 'nuova' | 'conferma' | 'codice'
const erroriCampo = ref<Partial<Record<Campo, string>>>({})
const campoAttuale = ref<{ $el: HTMLElement } | null>(null)

const normalizza = (v: string) => (conRecupero.value ? v.replace(/[\s-]/g, '') : v.replace(/\s/g, ''))

function erroreCodice(): string | undefined {
  const v = normalizza(codice.value)
  if (!v) return 'Il codice è obbligatorio.'
  if (conRecupero.value) return /^[A-Za-z0-9]{16}$/.test(v) ? undefined : 'Il codice di recupero ha 16 caratteri.'
  return /^\d{6}$/.test(v) ? undefined : 'Il codice ha 6 cifre.'
}

const controlli: Record<Campo, () => string | undefined> = {
  attuale: () => (passwordAttuale.value ? undefined : 'La password attuale è obbligatoria.'),
  nuova: () => erroreNuovaPassword(nuovaPassword.value),
  conferma: () => erroreConfermaPassword(conferma.value, nuovaPassword.value),
  codice: () => (conCodice.value ? erroreCodice() : undefined),
}

// Come negli altri form: l'errore compare all'invio e sparisce appena il campo è corretto.
function aggiorna(campo: Campo) {
  if (erroriCampo.value[campo]) erroriCampo.value[campo] = controlli[campo]()
}
function scrivi(campo: Campo, valore: string | number) {
  const v = String(valore)
  errore.value = null
  if (campo === 'attuale') passwordAttuale.value = v
  else if (campo === 'nuova') nuovaPassword.value = v
  else if (campo === 'conferma') conferma.value = v
  else codice.value = conRecupero.value ? v : normalizza(v)
  aggiorna(campo)
  if (campo === 'nuova') aggiorna('conferma')
}

function cambiaModo() {
  conRecupero.value = !conRecupero.value
  codice.value = ''
  errore.value = null
  delete erroriCampo.value.codice
}

function svuota() {
  passwordAttuale.value = ''
  nuovaPassword.value = ''
  conferma.value = ''
  codice.value = ''
  conRecupero.value = false
  errore.value = null
  erroriCampo.value = {}
}

function apri() {
  svuota()
  aperta.value = true
  void nextTick(() => campoAttuale.value?.$el?.focus())
}

function chiudi() {
  svuota()
  aperta.value = false
}

async function salva() {
  if (inCorso.value) return
  erroriCampo.value = Object.fromEntries(
    Object.entries(controlli).map(([campo, controllo]) => [campo, controllo()]).filter(([, messaggio]) => messaggio),
  )
  errore.value = null
  if (Object.keys(erroriCampo.value).length) return
  inCorso.value = true
  try {
    const v = normalizza(codice.value)
    const r = await cambiaPassword({
      passwordAttuale: passwordAttuale.value,
      nuovaPassword: nuovaPassword.value,
      ...(conCodice.value ? (conRecupero.value ? { codiceRecupero: v } : { codice: v }) : {}),
    })
    auth.sostituisciToken(r.token)
    chiudi()
    toast.success('Password cambiata. Gli altri dispositivi sono stati scollegati.')
    // Con un codice di recupero ne resta uno in meno: la card del secondo fattore va aggiornata.
    void auth.aggiornaProfilo().catch(() => {})
  } catch (e) {
    // Il 422 dice già che cosa è sbagliato (password attuale o codice).
    errore.value = e instanceof ApiError && e.status === 422 ? messaggioDelServer(e) : messaggioErroreDueFattori(e, '')
  } finally {
    inCorso.value = false
  }
}
</script>

<template>
  <Card v-if="auth.professionista" data-test="password-sezione" class="bg-(--surf) shadow-none ring-(--bd)" :class="{ 'sm:flex-row sm:items-center': !aperta }">
    <CardHeader :class="{ 'sm:flex-1': !aperta }">
      <div class="flex items-start gap-3.5">
        <span class="flex size-10 flex-none items-center justify-center rounded-xl bg-(--mint) text-(--green-d)" aria-hidden="true">
          <KeyRound :size="20" :stroke-width="1.8" />
        </span>
        <div class="min-w-0">
          <CardTitle class="font-heading font-semibold text-xl text-(--fg)">
            <h2>Password</h2>
          </CardTitle>
          <CardDescription class="mt-1 max-w-xl text-(--fg3)">
            La password con cui accedi allo studio. Se la cambi, gli altri dispositivi vengono scollegati e questo resta collegato.
          </CardDescription>
        </div>
      </div>
    </CardHeader>

    <CardContent>
      <div v-if="!aperta" class="flex sm:justify-end">
        <Button type="button" variant="neutral" data-test="password-apri" @click="apri"><KeyRound /> Cambia password</Button>
      </div>

      <form v-else class="max-w-sm space-y-4" novalidate data-test="password-form" @submit.prevent="salva">
        <!-- L'email serve ai gestori di password per aggiornare la credenziale giusta. -->
        <input type="email" name="email" autocomplete="username" :value="auth.professionista.email" class="sr-only" tabindex="-1" aria-hidden="true" readonly />

        <div class="space-y-1.5">
          <Label for="pwd-attuale" class="text-[13px] font-medium text-(--fg3)">Password attuale</Label>
          <Input
            id="pwd-attuale" ref="campoAttuale" data-test="pwd-attuale" type="password" autocomplete="current-password"
            :model-value="passwordAttuale" :aria-invalid="!!erroriCampo.attuale"
            :aria-describedby="erroriCampo.attuale ? 'pwd-attuale-errore' : undefined"
            class="h-11 w-full rounded-xl" @update:model-value="scrivi('attuale', $event)"
          />
          <p v-if="erroriCampo.attuale" id="pwd-attuale-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ erroriCampo.attuale }}</p>
        </div>

        <div class="space-y-1.5">
          <Label for="pwd-nuova" class="text-[13px] font-medium text-(--fg3)">Nuova password</Label>
          <Input
            id="pwd-nuova" data-test="pwd-nuova" type="password" autocomplete="new-password"
            :model-value="nuovaPassword" :aria-invalid="!!erroriCampo.nuova" aria-describedby="pwd-nuova-aiuto"
            class="h-11 w-full rounded-xl" @update:model-value="scrivi('nuova', $event)"
          />
          <p v-if="erroriCampo.nuova" id="pwd-nuova-aiuto" role="alert" class="text-xs font-medium text-(--danger)">{{ erroriCampo.nuova }}</p>
          <p v-else id="pwd-nuova-aiuto" class="text-xs text-(--fg3)">Almeno 8 caratteri.</p>
        </div>

        <div class="space-y-1.5">
          <Label for="pwd-conferma" class="text-[13px] font-medium text-(--fg3)">Ripeti la nuova password</Label>
          <Input
            id="pwd-conferma" data-test="pwd-conferma" type="password" autocomplete="new-password"
            :model-value="conferma" :aria-invalid="!!erroriCampo.conferma"
            :aria-describedby="erroriCampo.conferma ? 'pwd-conferma-errore' : undefined"
            class="h-11 w-full rounded-xl" @update:model-value="scrivi('conferma', $event)"
          />
          <p v-if="erroriCampo.conferma" id="pwd-conferma-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ erroriCampo.conferma }}</p>
        </div>

        <div v-if="conCodice" class="space-y-1.5">
          <Label for="pwd-codice" class="text-[13px] font-medium text-(--fg3)">{{ conRecupero ? 'Codice di recupero' : 'Codice dell\'app di autenticazione' }}</Label>
          <Input
            id="pwd-codice" data-test="pwd-codice" type="text" :inputmode="conRecupero ? 'text' : 'numeric'" autocomplete="one-time-code"
            :maxlength="conRecupero ? 19 : 12" :placeholder="conRecupero ? 'XXXX-XXXX-XXXX-XXXX' : '000 000'" spellcheck="false"
            :model-value="codice" :aria-invalid="!!erroriCampo.codice"
            :aria-describedby="erroriCampo.codice ? 'pwd-codice-errore' : undefined"
            :class="['h-11 w-full rounded-xl tabular-nums', conRecupero ? 'uppercase tracking-widest' : 'max-w-48 text-center tracking-[0.3em]']"
            @update:model-value="scrivi('codice', $event)"
          />
          <p v-if="erroriCampo.codice" id="pwd-codice-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ erroriCampo.codice }}</p>
          <Button type="button" variant="link" size="sm" class="h-auto p-0 text-xs font-semibold text-(--green) hover:text-(--green-d)" data-test="pwd-modo" @click="cambiaModo">
            {{ conRecupero ? 'Usa il codice dell\'app' : 'Usa un codice di recupero' }}
          </Button>
        </div>

        <p v-if="errore" data-test="password-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ errore }}</p>

        <div class="flex flex-wrap gap-2">
          <Button type="submit" :disabled="inCorso" data-test="password-salva">
            <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" /><KeyRound v-else />
            {{ inCorso ? 'Salvataggio…' : 'Cambia password' }}
          </Button>
          <Button type="button" variant="neutral" :disabled="inCorso" data-test="password-annulla" @click="chiudi">Annulla</Button>
        </div>
      </form>
    </CardContent>
  </Card>
</template>
