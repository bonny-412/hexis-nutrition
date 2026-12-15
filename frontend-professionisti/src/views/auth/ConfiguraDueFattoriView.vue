<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { LogOut } from '@lucide/vue'
import { useEsci } from '@/composables/useEsci'
import AccessoLayout from '@/components/auth/AccessoLayout.vue'
import AttivazioneDueFattori from '@/components/impostazioni/AttivazioneDueFattori.vue'
import { Button } from '@/components/ui/button'

// Il professionista deve avere l'accesso a due fattori ma non l'ha ancora (spec §11): la guardia del router
// porta qui da qualunque pagina. Finita l'attivazione si torna dov'era diretto.
const router = useRouter()
const route = useRoute()

function attivato() {
  const destinazione = typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/') ? route.query.redirect : '/'
  void router.replace(destinazione)
}

const esci = useEsci()
</script>

<template>
  <AccessoLayout>
    <h1 class="font-heading text-3xl italic text-(--fg)">Attiva l'accesso a due fattori</h1>
    <div class="mt-6">
      <AttivazioneDueFattori obbligatoria @attivato="attivato" />
    </div>
    <Button type="button" variant="link" size="sm" class="mt-6 h-auto p-0 text-xs font-medium text-(--fg3) hover:text-(--fg)" data-test="configura-esci" @click="esci">
      <LogOut /> Esci
    </Button>
  </AccessoLayout>
</template>
