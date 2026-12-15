<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { LogOut, ShieldCheck } from '@lucide/vue'
import { useEsci } from '@/composables/useEsci'
import { Button } from '@/components/ui/button'
import { useAuthStore } from '@/stores/auth'
import AttivazioneDueFattori from '@/components/impostazioni/AttivazioneDueFattori.vue'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'

// Il server ha risposto 403 DUE_FATTORI_DA_CONFIGURARE mentre si lavorava (spec §11): l'attivazione si fa qui,
// sopra la pagina, così i dati già scritti restano nei campi. Non si chiude con Esc né cliccando fuori.
// Lo stato è locale perché `sostituisciToken` spegne il segnale appena il codice è confermato, mentre i codici
// di recupero devono restare a video fino a "Fatto".
const auth = useAuthStore()
const route = useRoute()
const aperto = ref(false)
// "Esci" è l'unica altra azione (spec §11): passa dalla navigazione verso il login, quindi una pagina con
// modifiche non salvate chiede prima la sua conferma di uscita.
const esci = useEsci()

// Senza token (logout) la finestra non serve più. A sessione scaduta il token manca solo per il tempo del riaccesso:
// la finestra si nasconde (l'attivazione senza token darebbe solo 401) e torna se l'obbligo resta.
watch(() => auth.token, (token) => { if (!token && !auth.sessioneScaduta) aperto.value = false })
// Nella pagina /configura-accesso l'attivazione c'è già: un 403 in ritardo non ne apre una seconda sopra.
const visibile = computed(() => aperto.value && !auth.sessioneScaduta && route.name !== 'configura-accesso')

watch(() => auth.dueFattoriDaConfigurare, (daConfigurare) => {
  if (daConfigurare) aperto.value = true
}, { immediate: true })
</script>

<template>
  <AlertDialog :open="visibile">
    <AlertDialogContent data-test="due-fattori-obbligatorio" class="sm:max-w-xl" @escape-key-down.prevent>
      <AlertDialogHeader>
        <AlertDialogTitle class="flex items-center gap-2"><ShieldCheck :size="20" aria-hidden="true" /> Attiva l'accesso a due fattori</AlertDialogTitle>
        <AlertDialogDescription>Quello che hai scritto su questa pagina resta com'è: finita l'attivazione potrai salvarlo.</AlertDialogDescription>
      </AlertDialogHeader>
      <AttivazioneDueFattori v-if="visibile" obbligatoria @attivato="aperto = false" />
      <Button type="button" variant="link" size="sm" class="h-auto justify-self-start p-0 text-xs font-medium text-(--fg3) hover:text-(--fg)" data-test="due-fattori-esci" @click="esci">
        <LogOut /> Esci
      </Button>
    </AlertDialogContent>
  </AlertDialog>
</template>
