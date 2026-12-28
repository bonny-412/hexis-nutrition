<script setup lang="ts">
import { computed } from 'vue'
import { Button } from '@/components/ui/button'
import { Check, Save, X } from '@lucide/vue'

// Barra "Annulla / Salva" dei form lunghi (nuovo paziente, visita, piano): resta in fondo all'area
// che scorre (sticky dentro il <main> di AppShell) e a fine pagina si appoggia sotto l'ultimo contenuto.
// È una card flottante: sticky si ferma al bordo del padding di 16 px del <main>, quindi resta staccata
// dal fondo come dai lati. Ha l'ombra perché sta sopra la pagina (ADR 0009, "Ombre").
// Lo stato "modificato" e la logica di uscita restano nelle view: qui c'è solo la presentazione.
const props = withDefaults(
  defineProps<{
    modificato: boolean
    inCorso: boolean
    etichettaSalva: string
    salvaDisabilitato?: boolean
    tipoSalva?: 'submit' | 'button'
    dataTestAnnulla?: string
    /** Frase dell'ultimo salvataggio ("Salvato alle 11:42", "Salvato il 20 nov alle 16:30"), mostrata senza modifiche in sospeso. */
    ultimoSalvataggio?: string | null
    /**
     * Per le pagine su cui si resta dopo il salvataggio (piano alimentare): senza modifiche "Salva" sparisce e
     * "Annulla" diventa "Chiudi", perché non c'è niente da salvare né da annullare (deciso il 28/11/2026).
     */
    soloChiudiSeNonModificato?: boolean
  }>(),
  {
    salvaDisabilitato: false, tipoSalva: 'submit', dataTestAnnulla: 'btn-annulla', ultimoSalvataggio: null,
    soloChiudiSeNonModificato: false,
  },
)

/** Niente da salvare: sul telefono basta una riga bassa, che copra il meno possibile dei pasti. */
const soloChiudi = computed(() => props.soloChiudiSeNonModificato && !props.modificato && !props.inCorso)

const emit = defineEmits<{ annulla: []; salva: [] }>()
// Slot `azione`: il passo successivo quando non c'è niente da salvare (piano: «Attiva piano»).
defineSlots<{ azione?: () => unknown }>()
</script>

<template>
  <div
    data-test="barra-azioni-form"
    class="sticky bottom-0 z-20 flex rounded-2xl border border-(--bd) bg-(--surf) shadow-lg sm:ml-auto sm:w-fit sm:flex-row sm:items-center sm:gap-4 sm:p-2.5 print:hidden"
    :class="soloChiudi ? 'items-center justify-between gap-3 p-1.5' : 'flex-col gap-2 p-2.5'"
  >
    <p class="flex min-h-4 items-center gap-2 px-1.5 text-xs text-(--fg3) empty:hidden sm:pl-2.5 sm:pr-0" aria-live="polite">
      <template v-if="modificato">
        <span class="size-2 shrink-0 rounded-full bg-(--lime) ring-1 ring-(--green)/30" aria-hidden="true" />
        Modifiche non salvate
      </template>
      <template v-else-if="ultimoSalvataggio">
        <span class="flex size-5 shrink-0 items-center justify-center rounded-full bg-(--mint) text-(--green)" aria-hidden="true">
          <Check :size="12" :stroke-width="3" />
        </span>
        <!-- Sotto i 360 px, con due pulsanti accanto, resta la spunta e il testo lo sentono gli screen reader. -->
        <span data-test="salvato-alle" :class="soloChiudi && $slots.azione && 'max-[359px]:sr-only'">{{ ultimoSalvataggio }}</span>
      </template>
    </p>
    <div class="flex items-center gap-2">
      <Button
        type="button"
        variant="neutral"
        size="lg"
        class="rounded-xl"
        :class="!soloChiudi && 'flex-1 sm:flex-none'"
        :data-test="dataTestAnnulla"
        :disabled="inCorso"
        @click="emit('annulla')"
      >
        <X :size="16" />
        {{ soloChiudiSeNonModificato && !modificato ? 'Chiudi' : 'Annulla' }}
      </Button>
      <Button
        v-if="!soloChiudiSeNonModificato || modificato || inCorso"
        :type="tipoSalva"
        size="lg"
        class="flex-1 rounded-xl sm:flex-none"
        data-test="btn-salva"
        :disabled="inCorso || salvaDisabilitato"
        @click="tipoSalva === 'button' && emit('salva')"
      >
        <Save :size="16" />
        {{ inCorso ? 'Salvataggio…' : etichettaSalva }}
      </Button>
      <slot v-if="soloChiudi" name="azione" />
    </div>
  </div>
</template>
