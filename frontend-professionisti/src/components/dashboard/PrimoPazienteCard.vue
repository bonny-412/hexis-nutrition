<script setup lang="ts">
import { UserPlus } from '@lucide/vue'
import { Button } from '@/components/ui/button'
</script>

<template>
  <!-- Protagonista della Dashboard finché non c'è nessun paziente: prende il posto dei riquadri senza dati. -->
  <section
    class="flex flex-col items-center rounded-2xl border border-(--bd) bg-(--surf) px-5 pt-7 pb-8 text-center shadow-(--elev) sm:px-6 sm:pt-11 sm:pb-12"
    aria-labelledby="titolo-primo-paziente"
    data-test="dashboard-primo-paziente"
  >
    <span class="flex size-16 items-center justify-center rounded-full bg-(--mint) text-(--green-d)" aria-hidden="true">
      <UserPlus :size="32" :stroke-width="1.5" />
    </span>
    <h2 id="titolo-primo-paziente" class="mt-3.5 font-heading text-xl text-(--fg)">Inizia dal primo paziente</h2>
    <p class="mt-1.5 max-w-[46ch] text-[15px] text-balance text-(--fg3)">Dalla sua scheda registri le visite, prepari i piani alimentari e segui i progressi nel tempo.</p>
    <Button as-child size="lg" class="mt-4.5">
      <router-link to="/pazienti/nuovo"><UserPlus :size="16" /> Nuovo paziente</router-link>
    </Button>
  </section>
</template>
