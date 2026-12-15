<script setup lang="ts">
import { computed, ref } from 'vue'
import { ShieldAlert, X } from '@lucide/vue'
import { useAuthStore } from '@/stores/auth'
import { Button } from '@/components/ui/button'

// Invito della Dashboard ad attivare l'accesso a due fattori (spec §14). Chiuso, si riapre dopo 30 giorni.
const CHIAVE = 'hexis-avviso-2fa-chiuso-il'
const GIORNI = 30

const auth = useAuthStore()

function chiusoDaPoco(): boolean {
  try {
    const grezzo = localStorage.getItem(CHIAVE)
    const quando = grezzo ? Date.parse(grezzo) : NaN
    return !Number.isNaN(quando) && Date.now() - quando < GIORNI * 24 * 60 * 60 * 1000
  } catch {
    return false
  }
}

const chiuso = ref(chiusoDaPoco())
const visibile = computed(() => {
  const p = auth.professionista
  return !!p && p.dueFattoriDisponibile === true && p.dueFattoriAttivo !== true && !chiuso.value
})

function chiudi() {
  chiuso.value = true
  try {
    localStorage.setItem(CHIAVE, new Date().toISOString())
  } catch {
    // Storage bloccato: l'avviso resta chiuso finché non si ricarica la pagina.
  }
}
</script>

<template>
  <section
    v-if="visibile"
    data-test="proteggi-accesso"
    aria-labelledby="proteggi-accesso-titolo"
    class="flex flex-wrap items-center gap-x-4 gap-y-3 rounded-2xl border border-(--bd) bg-(--surf) py-3.5 pr-3 pl-4"
  >
    <span class="flex size-10 flex-none items-center justify-center rounded-xl bg-(--mint) text-(--green-d)" aria-hidden="true">
      <ShieldAlert :size="20" :stroke-width="1.8" />
    </span>
    <div class="min-w-56 flex-1">
      <h2 id="proteggi-accesso-titolo" class="text-[15px] font-semibold text-(--fg)">Proteggi l'accesso al tuo studio</h2>
      <p class="mt-0.5 text-sm text-(--fg3)">Con l'accesso a due fattori, la password da sola non basta per entrare.</p>
    </div>
    <div class="flex items-center gap-1.5">
      <Button as-child>
        <router-link to="/impostazioni" data-test="proteggi-accesso-vai">Attiva in Impostazioni</router-link>
      </Button>
      <Button type="button" variant="ghost" size="icon-sm" aria-label="Chiudi l'avviso" data-test="proteggi-accesso-chiudi" class="text-(--fg3)" @click="chiudi">
        <X />
      </Button>
    </div>
  </section>
</template>
