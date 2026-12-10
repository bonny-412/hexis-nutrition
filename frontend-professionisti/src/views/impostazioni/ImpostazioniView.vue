<script setup lang="ts">
import { ref } from 'vue'
import { Settings } from '@lucide/vue'
import AppShell from '@/components/AppShell.vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import GoogleCalendarSezione from '@/components/impostazioni/GoogleCalendarSezione.vue'

// La sezione Google Calendar compare solo se il server ha le credenziali; `null` = ancora in lettura.
const googleDisponibile = ref<boolean | null>(null)
</script>

<template>
  <AppShell>
    <div class="mx-auto max-w-3xl">
      <div class="mb-6">
        <h1 class="font-heading text-3xl italic text-(--fg)">Impostazioni</h1>
        <p class="mt-1 text-sm text-(--fg3)">Collegamenti e preferenze del tuo account.</p>
      </div>

      <GoogleCalendarSezione v-show="googleDisponibile !== false" @disponibile="googleDisponibile = $event" />

      <div v-if="googleDisponibile === false" class="rounded-2xl border border-(--bd) bg-(--surf)">
        <StatoVuoto :icona="Settings" titolo="Nessuna impostazione disponibile" testo="Per ora non c'è nulla da configurare qui." />
      </div>
    </div>
  </AppShell>
</template>
