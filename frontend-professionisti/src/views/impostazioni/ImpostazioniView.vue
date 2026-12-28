<script setup lang="ts">
import { ref } from 'vue'
import AppShell from '@/components/AppShell.vue'
import DueFattoriSezione from '@/components/impostazioni/DueFattoriSezione.vue'
import GoogleCalendarSezione from '@/components/impostazioni/GoogleCalendarSezione.vue'
import CambiaPasswordSezione from '@/components/impostazioni/CambiaPasswordSezione.vue'
import AspettoSezione from '@/components/impostazioni/AspettoSezione.vue'

// La sezione Google Calendar compare solo se il server ha le credenziali; `null` = ancora in lettura.
const googleDisponibile = ref<boolean | null>(null)
</script>

<template>
  <AppShell>
    <div class="max-w-4xl">
      <div class="mb-6">
        <h1 class="font-heading text-3xl text-(--fg)">Impostazioni</h1>
        <p class="mt-1 text-sm text-(--fg3)">Collegamenti e preferenze del tuo account.</p>
      </div>

      <div class="flex flex-col gap-4">
        <CambiaPasswordSezione />
        <DueFattoriSezione />
        <GoogleCalendarSezione v-show="googleDisponibile !== false" @disponibile="googleDisponibile = $event" />
        <AspettoSezione />
      </div>
    </div>
  </AppShell>
</template>
