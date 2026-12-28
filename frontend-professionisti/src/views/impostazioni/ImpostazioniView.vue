<script setup lang="ts">
import { ref } from 'vue'
import AppShell from '@/components/AppShell.vue'
import DueFattoriSezione from '@/components/impostazioni/DueFattoriSezione.vue'
import GoogleCalendarSezione from '@/components/impostazioni/GoogleCalendarSezione.vue'
import CambiaPasswordSezione from '@/components/impostazioni/CambiaPasswordSezione.vue'
import GruppoImpostazioni from '@/components/impostazioni/GruppoImpostazioni.vue'
import AspettoSezione from '@/components/impostazioni/AspettoSezione.vue'

// La sezione Google Calendar compare solo se il server ha le credenziali; `null` = ancora in lettura.
const googleDisponibile = ref<boolean | null>(null)
</script>

<template>
  <AppShell>
    <div class="max-w-[67.5rem]">
      <div class="mb-6">
        <h1 class="font-heading text-3xl text-(--fg)">Impostazioni</h1>
        <p class="mt-1 text-sm text-(--fg3)">Collegamenti e preferenze del tuo account.</p>
      </div>

      <div class="space-y-7">
        <GruppoImpostazioni titolo="Accesso" descrizione="Chi può entrare nello studio.">
          <CambiaPasswordSezione />
          <DueFattoriSezione />
        </GruppoImpostazioni>
        <GruppoImpostazioni v-show="googleDisponibile !== false" titolo="Collegamenti" descrizione="Dove arrivano i tuoi appuntamenti.">
          <GoogleCalendarSezione @disponibile="googleDisponibile = $event" />
        </GruppoImpostazioni>
        <GruppoImpostazioni titolo="Aspetto" descrizione="Vale per questo browser.">
          <AspettoSezione />
        </GruppoImpostazioni>
      </div>
    </div>
  </AppShell>
</template>
