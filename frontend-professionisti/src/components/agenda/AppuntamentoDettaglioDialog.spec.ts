import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { Appuntamento } from '@/api/agenda'
import AppuntamentoDettaglioDialog from './AppuntamentoDettaglioDialog.vue'

const visita = {
  id: 'v1', tipo: 'VIDEOCONSULTO', stato: 'PROGRAMMATA', data: '2026-12-21', oraInizio: '10:00', durataMinuti: 45,
  dataFine: null, oraFine: null, giornataIntera: false, pazienteId: 'p1', pazienteNome: 'Anna', pazienteCognome: 'Ferri',
  testo: null, linkVideo: 'https://meet.example.com/abc', fatto: false,
} as unknown as Appuntamento

const cerca = (nome: string) => document.querySelector<HTMLElement>(`[data-test="dettaglio-${nome}"]`)

async function monta(appuntamento: Appuntamento) {
  const wrapper = mount(AppuntamentoDettaglioDialog, { attachTo: document.body, props: { aperto: true, appuntamento } })
  await flushPromises()
  return wrapper
}

async function apriAltro() {
  cerca('altro')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
  await flushPromises()
}

afterEach(() => { document.body.innerHTML = '' })

describe('AppuntamentoDettaglioDialog', () => {
  it('per una visita tiene in vista solo Modifica e Avvia visita', async () => {
    const wrapper = await monta(visita)
    expect(cerca('modifica')).not.toBeNull()
    expect(cerca('avvia-visita')).not.toBeNull()
    expect(cerca('annulla')).toBeNull()
    expect(cerca('apri-video')).toBeNull()

    await apriAltro()
    expect(cerca('apri-cartella')).not.toBeNull()
    expect(cerca('apri-video')).not.toBeNull()
    cerca('annulla')!.click()
    await flushPromises()
    expect(wrapper.emitted('azione')).toEqual([[visita, 'ANNULLA']])
    expect(wrapper.emitted('update:aperto')).toContainEqual([false])
    wrapper.unmount()
  })

  it('dice «da concludere» accanto al tipo della visita finita ancora programmata', async () => {
    const passata = await monta({ ...visita, data: '2020-01-10' })
    expect(cerca('tipo')!.textContent).toBe('Videoconsulto · da concludere')
    passata.unmount()
    document.body.innerHTML = ''
    const futura = await monta({ ...visita, data: '2999-01-10' })
    expect(cerca('tipo')!.textContent).toBe('Videoconsulto')
    futura.unmount()
  })

  it('una visita conclusa offre solo la scheda del paziente', async () => {
    const wrapper = await monta({ ...visita, stato: 'CONCLUSA' })
    expect(cerca('altro')).toBeNull()
    expect(cerca('apri-cartella')).not.toBeNull()
    wrapper.unmount()
  })

  it('per un promemoria mette in Altro lo spostamento e l\'eliminazione', async () => {
    const wrapper = await monta({ ...visita, tipo: 'PROMEMORIA', stato: null, pazienteId: null, testo: 'Chiamare' } as unknown as Appuntamento)
    expect(cerca('fatto')).not.toBeNull()
    await apriAltro()
    expect(cerca('apri-cartella')).toBeNull()
    expect(cerca('sposta-domani')).not.toBeNull()
    expect(cerca('elimina')).not.toBeNull()
    wrapper.unmount()
  })

  describe('con più impegni sovrapposti', () => {
    const gruppo = ['v1', 'v2', 'v3'].map((id, i) => ({ ...visita, id, pazienteCognome: `Cognome${i + 1}`, durataMinuti: 45 + i * 15 }))

    async function montaGruppo(indice: number, impegni = gruppo) {
      const wrapper = mount(AppuntamentoDettaglioDialog, {
        attachTo: document.body, props: { aperto: true, appuntamento: impegni[indice]!, gruppo: impegni },
      })
      await flushPromises()
      return wrapper
    }
    const premi = (tasto: string) =>
      cerca('scorri')!.dispatchEvent(new KeyboardEvent('keydown', { key: tasto, bubbles: true }))

    it('dice a che punto si è e l\'orario di tutto il gruppo, e scorre con i pulsanti', async () => {
      const wrapper = await montaGruppo(1)
      expect(cerca('scorri')!.textContent).toContain('2 di 3')
      expect(cerca('scorri')!.textContent).toContain('10:00–11:15')
      cerca('precedente')!.click()
      cerca('successivo')!.click()
      expect(wrapper.emitted('vai')).toEqual([['v1'], ['v3']])
      wrapper.unmount()
    })

    it('scorre anche con le frecce della tastiera', async () => {
      const wrapper = await montaGruppo(1)
      premi('ArrowLeft')
      premi('ArrowRight')
      expect(wrapper.emitted('vai')).toEqual([['v1'], ['v3']])
      wrapper.unmount()
    })

    it('agli estremi si ferma, senza togliere il fuoco al pulsante', async () => {
      const wrapper = await montaGruppo(2)
      expect(cerca('successivo')!.getAttribute('aria-disabled')).toBe('true')
      expect(cerca('successivo')!.hasAttribute('disabled')).toBe(false)
      expect(cerca('precedente')!.getAttribute('aria-disabled')).toBe('false')
      cerca('successivo')!.click()
      premi('ArrowRight')
      expect(wrapper.emitted('vai')).toBeUndefined()
      wrapper.unmount()
    })

    it('con un impegno solo resta il popup di sempre', async () => {
      const wrapper = await montaGruppo(0, gruppo.slice(0, 1))
      expect(cerca('scorri')).toBeNull()
      wrapper.unmount()
    })
  })
})
