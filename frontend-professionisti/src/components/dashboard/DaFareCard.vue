<script setup lang="ts">
import { computed } from 'vue'
import { CircleCheck, RotateCcw } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import type { Paziente } from '@/api/pazienti'
import type { PianoAlimentareRigaLista } from '@/api/pianiAlimentari'
import { Button } from '@/components/ui/button'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import { AREA_PAZIENTE_ATTIVA } from '@/config/funzioni'
import type { GruppoDaFare } from './daFare'
import PazientiDaInvitareCard from './PazientiDaInvitareCard.vue'
import PianiCard from './PianiCard.vue'
import VisiteDaConcludereCard from './VisiteDaConcludereCard.vue'

/** Le cose da fare, una card per tipo: ognuna c'è solo se ha qualcosa (o se non si è caricata). */
const props = defineProps<{
  daConcludere: GruppoDaFare<Appuntamento>
  senzaPiano: GruppoDaFare<Paziente>
  senzaPianoDa: string
  inScadenza: GruppoDaFare<PianoAlimentareRigaLista>
  bozze: GruppoDaFare<PianoAlimentareRigaLista>
  maiInvitati: GruppoDaFare<Paziente>
  oggi: string
  fineFinestraScadenze: string
  /** Non si è caricato niente: un solo avviso invece di uno per card. */
  tuttoFallito: boolean
  caricamento?: boolean
  /** Sul telefono le visite stanno in cima alla pagina e il resto più sotto. Senza, tutto insieme. */
  parte?: 'visite' | 'resto'
}>()
const emit = defineEmits<{ invitato: [id: string]; riprova: [] }>()

const daMostrare = (g: GruppoDaFare<unknown>) => g.voci === null || g.voci.length > 0
const visite = computed(() => !props.tuttoFallito && daMostrare(props.daConcludere))
const piani = computed(() => !props.tuttoFallito && [props.senzaPiano, props.inScadenza, props.bozze].some(daMostrare))
const inviti = computed(() => AREA_PAZIENTE_ATTIVA && !props.tuttoFallito && daMostrare(props.maiInvitati))
</script>

<template>
  <div class="space-y-4 empty:hidden" data-test="dashboard-da-fare">
    <CaricamentoLista v-if="caricamento" class="rounded-2xl border border-(--bd) bg-(--surf)" etichetta="Caricamento delle attività da fare" :righe="3" data-test="dashboard-da-fare-skeleton" />
    <template v-else>
      <VisiteDaConcludereCard v-if="visite && parte !== 'resto'" :da-concludere="daConcludere" :oggi="oggi" @riprova="emit('riprova')" />
      <template v-if="parte !== 'visite'">
        <PianiCard
          v-if="piani" :senza-piano="senzaPiano" :senza-piano-da="senzaPianoDa" :in-scadenza="inScadenza" :bozze="bozze"
          :oggi="oggi" :fine-finestra-scadenze="fineFinestraScadenze" @riprova="emit('riprova')"
        />
        <PazientiDaInvitareCard v-if="inviti" :mai-invitati="maiInvitati" @invitato="emit('invitato', $event)" @riprova="emit('riprova')" />
        <section v-if="!visite && !piani && !inviti" class="rounded-2xl border border-(--bd) bg-(--surf)">
          <header class="px-5 pt-4 pb-1">
            <h2 class="font-heading text-lg text-(--fg)">Da fare</h2>
          </header>
          <div v-if="tuttoFallito" class="flex flex-wrap items-center justify-between gap-2 px-5 pb-5">
            <p class="text-sm text-(--fg3)" role="status">Non è stato possibile caricare le attività.</p>
            <Button type="button" variant="neutral" size="sm" aria-label="Riprova a caricare le attività da fare" @click="emit('riprova')"><RotateCcw /> Riprova</Button>
          </div>
          <StatoVuoto
            v-else
            compatto
            :icona="CircleCheck"
            titolo="Niente in sospeso"
            :testo="AREA_PAZIENTE_ATTIVA ? 'Nessuna visita da concludere, nessun piano da preparare, in scadenza o in bozza, tutti i pazienti sono stati invitati.' : 'Nessuna visita da concludere, nessun piano da preparare, in scadenza o in bozza.'"
          />
        </section>
      </template>
    </template>
  </div>
</template>
