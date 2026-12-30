<script setup lang="ts">
import { ref } from 'vue'
import { toast } from 'vue-sonner'
import { ChevronRight, Mail, RotateCcw } from '@lucide/vue'
import { invita, type Paziente } from '@/api/pazienti'
import { Button } from '@/components/ui/button'
import type { GruppoDaFare } from './daFare'

/** Esiste solo con l'area paziente accesa (decisione 0012). */
defineProps<{ maiInvitati: GruppoDaFare<Paziente> }>()
const emit = defineEmits<{ invitato: [id: string]; riprova: [] }>()

/** Pazienti per cui l'invio dell'invito è in corso: il pulsante resta disabilitato fino alla risposta. */
const invioInCorso = ref(new Set<string>())

async function onInvita(p: Paziente) {
  if (invioInCorso.value.has(p.id)) return
  invioInCorso.value.add(p.id)
  try {
    await invita(p.id)
    toast.success('Invito inviato.')
    emit('invitato', p.id)
  } catch {
    toast.error("Non è stato possibile inviare l'invito.")
  } finally {
    invioInCorso.value.delete(p.id)
  }
}
</script>

<template>
  <section class="rounded-2xl border border-(--bd) bg-(--surf) pb-3" data-test="da-fare-inviti">
    <header class="px-5 pt-4 pb-1">
      <h2 class="font-heading text-lg text-(--fg)">Pazienti da invitare</h2>
    </header>
    <div v-if="maiInvitati.voci === null" class="flex flex-wrap items-center justify-between gap-2 px-5 pt-1">
      <p class="min-w-40 flex-1 text-sm text-(--fg3)" role="status">Non è stato possibile caricare i pazienti da invitare.</p>
      <Button type="button" variant="neutral" size="sm" data-test="da-fare-riprova" aria-label="Riprova a caricare i pazienti da invitare" @click="emit('riprova')"><RotateCcw /> Riprova</Button>
    </div>
    <ul v-else>
      <li v-for="p in maiInvitati.voci" :key="p.id" class="flex items-center gap-3 px-5 py-2">
        <router-link :to="`/pazienti/${p.id}`" class="min-w-0 flex-1 group">
          <p class="truncate text-sm font-semibold text-(--fg) group-hover:text-(--green)">{{ p.nome }} {{ p.cognome }}</p>
          <p class="truncate text-xs text-(--fg3)">{{ p.email }}</p>
        </router-link>
        <Button
          size="sm"
          variant="neutral"
          class="shrink-0"
          data-test="da-fare-invita"
          :disabled="invioInCorso.has(p.id)"
          @click="onInvita(p)"
        >
          <Mail :size="14" /> {{ invioInCorso.has(p.id) ? 'Invio…' : 'Invita' }}
        </Button>
      </li>
    </ul>
    <router-link
      v-if="maiInvitati.voci && maiInvitati.totale > maiInvitati.voci.length"
      :to="{ name: 'pazienti', query: { statoAccount: 'MAI_INVITATO' } }"
      class="group mx-5 inline-flex items-center gap-0.5 text-xs font-semibold text-(--green) hover:text-(--green-d)"
    >Vedi tutti <ChevronRight :size="14" aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:translate-x-0.5" /></router-link>
  </section>
</template>
