import { toast } from 'vue-sonner'
import { esporta } from '@/api/pazienti'
import { scaricaBlob } from './scarica'

/** Scarica lo ZIP con tutti i dati del paziente. Restituisce false se non ci è riuscito (l'errore è già mostrato). */
export async function esportaPaziente(id: string): Promise<boolean> {
  try {
    const { blob, nomeFile } = await esporta(id)
    scaricaBlob(blob, nomeFile ?? 'dati-paziente.zip')
    toast.success('Dati esportati. Rileggili prima di consegnarli: ci sono anche le tue note.')
    return true
  } catch {
    toast.error('Non è stato possibile esportare i dati. Riprova.')
    return false
  }
}
