<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { Settings } from '@lucide/vue'
import { useAuthStore } from '@/stores/auth'
import { Button } from '@/components/ui/button'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'

// Dopo un accesso con un codice di recupero (spec §7): chi lo usa ha probabilmente perso il telefono, quindi
// lo si invita a configurare di nuovo l'app di autenticazione. Sta in App.vue perché il login, intanto, è già finito.
const auth = useAuthStore()
const router = useRouter()

const rimasti = computed(() => auth.avvisoCodiceRecupero?.rimasti ?? 0)
const rimastiTesto = computed(() => {
  if (rimasti.value === 0) return 'Non te ne restano altri'
  return rimasti.value === 1 ? 'Ti resta 1 codice' : `Ti restano ${rimasti.value} codici`
})

function vaiAlleImpostazioni() {
  auth.chiudiAvvisoCodiceRecupero()
  void router.push({ name: 'impostazioni' })
}
</script>

<template>
  <AlertDialog :open="auth.avvisoCodiceRecupero !== null">
    <AlertDialogContent data-test="avviso-codice-recupero">
      <AlertDialogHeader>
        <AlertDialogTitle>Hai usato un codice di recupero</AlertDialogTitle>
        <AlertDialogDescription>
          {{ rimastiTesto }}, e ogni codice vale una sola volta. Se hai perso il telefono, configura di nuovo l'app di
          autenticazione dalle Impostazioni.
        </AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <Button type="button" variant="neutral" data-test="avviso-piu-tardi" @click="auth.chiudiAvvisoCodiceRecupero()">
          Più tardi
        </Button>
        <Button type="button" data-test="avviso-vai-impostazioni" @click="vaiAlleImpostazioni">
          <Settings /> Vai a Impostazioni
        </Button>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
