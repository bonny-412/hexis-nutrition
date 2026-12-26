import { computed, ref, watch, type Ref } from 'vue'
import { elenco, type Appuntamento } from '@/api/agenda'
import { eVisitaAttiva } from '@/utils/agendaStile'

/**
 * Appuntamento che si conclude salvando una nuova visita.
 *
 * - Se si parte da un appuntamento ("Avvia visita", o una visita di oggi scelta dall'elenco) è quello, anche
 *   cambiando la data della visita.
 * - Altrimenti è il primo appuntamento ancora programmato del paziente nella data della visita, e si ricalcola
 *   quando la data cambia.
 *
 * In entrambi i casi si può scollegare o sceglierne un altro dello stesso giorno. Senza paziente o senza data
 * (form non mostrato, visita in modifica) non si collega nulla.
 */
export function useAppuntamentoDellaVisita(
  pazienteId: Ref<string | undefined>,
  data: Ref<string | undefined>,
  idIniziale?: string,
) {
  const idDiPartenza = ref(idIniziale)
  const idScelto = ref<string>()
  const scollegato = ref(false)
  const delGiorno = ref<Appuntamento[]>([])
  // Resta anche dopo un cambio di data, quando non è più tra quelli del giorno.
  const diPartenza = ref<Appuntamento>()
  const errore = ref(false)

  let richiesta = 0
  let inCorso: Promise<void> = Promise.resolve()

  async function carica() {
    const questa = ++richiesta
    errore.value = false
    const paziente = pazienteId.value
    const giorno = data.value
    if (!paziente || !giorno) {
      delGiorno.value = []
      return
    }
    try {
      const eventi = await elenco(giorno, giorno)
      if (questa !== richiesta) return
      delGiorno.value = eventi
        .filter((a) => eVisitaAttiva(a) && a.stato === 'PROGRAMMATA' && a.pazienteId === paziente)
        .sort((x, y) => (x.oraInizio ?? '').localeCompare(y.oraInizio ?? ''))
      diPartenza.value = delGiorno.value.find((a) => a.id === idDiPartenza.value) ?? diPartenza.value
    } catch {
      if (questa !== richiesta) return
      delGiorno.value = []
      errore.value = true
    }
  }

  function ricarica(): Promise<void> {
    inCorso = carica()
    return inCorso
  }

  /** Da chiamare quando cambia il paziente: riparte da capo, con l'eventuale appuntamento scelto insieme a lui. */
  function riparti(id?: string) {
    idDiPartenza.value = id
    diPartenza.value = undefined
    idScelto.value = undefined
    scollegato.value = false
    // Quelli del paziente di prima non valgono più, nemmeno mentre si carica.
    delGiorno.value = []
  }

  watch([pazienteId, data], () => {
    idScelto.value = undefined
    // Chi ha scollegato l'appuntamento di partenza non se lo ritrova collegato cambiando la data.
    if (!idDiPartenza.value) {
      scollegato.value = false
      delGiorno.value = []
    }
    void ricarica()
  }, { immediate: true })

  const candidati = computed(() => {
    const partenza = diPartenza.value
    return partenza && !delGiorno.value.some((a) => a.id === partenza.id) ? [partenza, ...delGiorno.value] : delGiorno.value
  })
  /** L'appuntamento proposto, che sia collegato o no. */
  const idProposto = computed(() => idScelto.value ?? idDiPartenza.value ?? delGiorno.value[0]?.id)
  const id = computed(() => (scollegato.value ? undefined : idProposto.value))
  const daAgenda = computed(() => !!idDiPartenza.value && idProposto.value === idDiPartenza.value)

  return {
    /** Id da mandare al salvataggio; `undefined` se nessun appuntamento va concluso. */
    id,
    idProposto,
    candidati,
    scollegato,
    errore,
    /** Vero se l'appuntamento è quello da cui si è partiti, non uno trovato dalla data. */
    daAgenda,
    scegli: (nuovo: string) => { idScelto.value = nuovo },
    riparti,
    ricarica,
    /** Attende la ricerca in corso: salvando subito dopo aver cambiato la data il collegamento non si perde. */
    pronto: () => inCorso,
  }
}
