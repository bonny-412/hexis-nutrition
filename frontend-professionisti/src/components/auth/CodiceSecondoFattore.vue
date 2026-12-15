<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { Loader2 } from '@lucide/vue'
import { ApiError } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import { messaggioDelServer, messaggioTroppiTentativi } from '@/utils/messaggioDelServer'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'

// Passo del codice che segue la password (spec §5 e §12), usato dal login e dalla finestra "Sessione scaduta".
// La scadenza della sfida la fa rispettare il server: risponde 401 con codice SFIDA_SCADUTA.
const props = defineProps<{ sfida: string }>()
const emit = defineEmits<{
  /** `codiciRecuperoRimasti` c'è solo se si è entrati con un codice di recupero. */
  fatto: [esito: { codiciRecuperoRimasti?: number }]
  /** La verifica è in corso: chi ospita il passo non deve poter fare logout nel frattempo. */
  occupato: [inCorso: boolean]
  /** Si torna alla password; con `messaggio` quando la sfida non vale più. */
  ricomincia: [messaggio?: string]
}>()

const auth = useAuthStore()

const MSG_SFIDA_SCADUTA = 'Codice scaduto, inserisci di nuovo la password.'

const conRecupero = ref(false)
const valore = ref('')
const ricorda = ref(false)
const inCorso = ref(false)
const campo = ref<{ $el: HTMLElement } | null>(null)
// Errore di formato (sul campo, sparisce appena si corregge) e errore del server (resta finché non si riscrive).
const erroreCampo = ref<string | null>(null)
const erroreServer = ref<string | null>(null)

watch(inCorso, (v) => emit('occupato', v))

const messaggioMostrato = computed(() => erroreCampo.value ?? erroreServer.value)

/** Cifre del codice dell'app, ignorando gli spazi del "123 456" incollato. */
const normalizzatoTotp = (v: string) => v.replace(/\s/g, '')

function focalizzaCampo() {
  void nextTick(() => campo.value?.$el?.focus())
}
/** Codice di recupero senza trattini e spazi. */
const normalizzatoRecupero = (v: string) => v.replace(/[\s-]/g, '')

function validaCampo(v: string): string | null {
  if (!v.trim()) return 'Il codice è obbligatorio.'
  if (conRecupero.value) {
    return /^[A-Za-z0-9]{16}$/.test(normalizzatoRecupero(v)) ? null : 'Il codice di recupero ha 16 caratteri.'
  }
  return /^\d{6}$/.test(normalizzatoTotp(v)) ? null : 'Il codice ha 6 cifre.'
}

function onInput(nuovo: string | number) {
  // Del codice dell'app contano solo le cifre: gli spazi (anche non separabili) si tolgono subito.
  valore.value = conRecupero.value ? String(nuovo) : normalizzatoTotp(String(nuovo))
  erroreServer.value = null
  if (erroreCampo.value) erroreCampo.value = validaCampo(valore.value)
}

function cambiaModo(recupero: boolean) {
  conRecupero.value = recupero
  valore.value = ''
  erroreCampo.value = null
  erroreServer.value = null
  focalizzaCampo()
}

async function onSubmit() {
  if (inCorso.value) return
  erroreCampo.value = validaCampo(valore.value)
  erroreServer.value = null
  if (erroreCampo.value) return
  inCorso.value = true
  try {
    const esito = conRecupero.value
      ? await auth.confermaCodice(props.sfida, { codiceRecupero: valore.value.trim() }, false)
      : await auth.confermaCodice(props.sfida, { codice: normalizzatoTotp(valore.value) }, ricorda.value)
    emit('fatto', conRecupero.value ? esito : {})
  } catch (e) {
    if (e instanceof ApiError) {
      const dalServer = messaggioDelServer(e)
      if (e.status === 401 && e.codice === 'SFIDA_SCADUTA') {
        emit('ricomincia', MSG_SFIDA_SCADUTA)
      } else if (e.status === 401) {
        erroreServer.value = 'Il codice non è corretto.'
      } else if (e.status === 429) {
        erroreServer.value = messaggioTroppiTentativi(e)
      } else if (e.status === 409) {
        erroreServer.value = 'Non è possibile verificare il codice: contatta l\'assistenza.'
      } else if (e.status === 400) {
        erroreServer.value = 'Il codice non ha un formato valido.'
      } else if (e.status < 500) {
        // Rifiuto con un motivo (es. account non ammesso): lo si dice com'è, come nella finestra "Sessione scaduta".
        erroreServer.value = dalServer
      } else {
        erroreServer.value = 'Server non raggiungibile. Riprova tra poco.'
      }
    } else {
      erroreServer.value = 'Server non raggiungibile. Riprova tra poco.'
    }
  } finally {
    inCorso.value = false
  }
}

onMounted(focalizzaCampo)
</script>

<template>
  <form class="space-y-4" novalidate data-test="codice-form" @submit.prevent="onSubmit">
    <div class="space-y-1.5">
      <Label for="codice-campo" class="text-[13px] font-medium text-(--fg3)">
        {{ conRecupero ? 'Codice di recupero' : 'Codice dell\'app di autenticazione' }}
      </Label>
      <Input
        id="codice-campo"
        ref="campo"
        data-test="codice-campo"
        :model-value="valore"
        type="text"
        :inputmode="conRecupero ? 'text' : 'numeric'"
        autocomplete="one-time-code"
        :maxlength="conRecupero ? 19 : 12"
        :placeholder="conRecupero ? 'XXXX-XXXX-XXXX-XXXX' : '000 000'"
        :aria-invalid="!!messaggioMostrato"
        :aria-describedby="messaggioMostrato ? 'codice-errore' : undefined"
        spellcheck="false"
        autocapitalize="characters"
        :class="[
          'h-12 w-full rounded-xl border-(--bd) bg-(--surf) dark:bg-(--surf) px-3.5 text-center tabular-nums transition-all focus-visible:ring-2 focus-visible:ring-(--green)',
          conRecupero ? 'text-base uppercase tracking-widest' : 'text-xl tracking-[0.35em]',
        ]"
        @update:model-value="onInput"
      />
      <p v-if="messaggioMostrato" id="codice-errore" data-test="codice-errore" role="alert" class="text-xs font-medium text-(--danger)">
        {{ messaggioMostrato }}
      </p>
      <p v-else class="text-xs text-(--fg3)">
        {{ conRecupero ? 'Uno dei codici che hai salvato quando hai attivato la verifica. Ogni codice vale una volta sola.' : 'Apri l\'app di autenticazione e inserisci il codice di 6 cifre.' }}
      </p>
    </div>

    <div v-if="!conRecupero" class="flex items-center gap-2">
      <Checkbox id="codice-ricorda" v-model="ricorda" data-test="codice-ricorda" class="rounded-md border-(--bd) data-[state=checked]:bg-(--green)" />
      <Label for="codice-ricorda" class="cursor-pointer text-xs font-medium text-(--fg2)">
        Ricorda questo dispositivo per 30 giorni
      </Label>
    </div>

    <Button
      type="submit"
      :disabled="inCorso"
      data-test="codice-conferma"
      class="h-11 w-full rounded-xl bg-(--green) text-sm font-semibold text-(--on-green) transition-all hover:bg-(--green-d) active:not-aria-[haspopup]:translate-y-0.5"
    >
      <Loader2 v-if="inCorso" :size="18" class="mr-2 animate-spin" />
      <span>{{ inCorso ? 'Verifica in corso…' : 'Conferma' }}</span>
    </Button>

    <div class="flex items-center justify-between gap-2">
      <Button
        v-if="!conRecupero"
        type="button"
        variant="link"
        size="sm"
        class="h-auto p-0 text-xs font-semibold text-(--green) hover:text-(--green-d)"
        data-test="codice-usa-recupero"
        @click="cambiaModo(true)"
      >
        Usa un codice di recupero
      </Button>
      <Button
        v-else
        type="button"
        variant="link"
        size="sm"
        class="h-auto p-0 text-xs font-semibold text-(--green) hover:text-(--green-d)"
        data-test="codice-usa-app"
        @click="cambiaModo(false)"
      >
        Usa il codice dell'app
      </Button>
      <Button
        type="button"
        variant="link"
        size="sm"
        :disabled="inCorso"
        class="h-auto p-0 text-xs font-medium text-(--fg3) hover:text-(--fg)"
        data-test="codice-indietro"
        @click="emit('ricomincia')"
      >
        Torna alla password
      </Button>
    </div>
  </form>
</template>
