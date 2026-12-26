import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import DatePicker from './DatePicker.vue'

function popover(wrapper: ReturnType<typeof mount>) {
  return wrapper.findComponent({ name: 'Popover' })
}

describe('DatePicker', () => {
  it('parte chiuso e si apre quando il popover lo richiede', async () => {
    const wrapper = mount(DatePicker, { props: { modelValue: '' } })

    expect(popover(wrapper).props('open')).toBe(false)

    await popover(wrapper).vm.$emit('update:open', true)

    expect(popover(wrapper).props('open')).toBe(true)
  })

  it('chiude il popover quando si seleziona una data', async () => {
    const wrapper = mount(DatePicker, { props: { modelValue: '2026-01-01' } })
    await popover(wrapper).vm.$emit('update:open', true)
    expect(popover(wrapper).props('open')).toBe(true)

    await wrapper.setProps({ modelValue: '2026-01-15' })

    expect(popover(wrapper).props('open')).toBe(false)
  })

  it('non chiude il popover se il valore non cambia davvero', async () => {
    const wrapper = mount(DatePicker, { props: { modelValue: '2026-01-01' } })
    await popover(wrapper).vm.$emit('update:open', true)

    await wrapper.setProps({ modelValue: '2026-01-01' })

    expect(popover(wrapper).props('open')).toBe(true)
  })

  // Bug 08 del collaudo (27/11/2026): 31/02/2027 era segnalata come "obbligatoria".
  it('una data scritta ma inesistente lascia il modello vuoto e segnala il testo non valido', async () => {
    const wrapper = mount(DatePicker, { props: { modelValue: '', digitabile: true } })

    await wrapper.find('input').setValue('31022027')

    expect(wrapper.emitted('update:nonValido')?.at(-1)).toEqual([true])
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()

    await wrapper.find('input').setValue('28022027')
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual(['2027-02-28'])
    expect(wrapper.emitted('update:nonValido')?.at(-1)).toEqual([false])
  })

  // Campo data del secondo giro (26/12/2026): difetti D2, D3 e D8.
  describe('scrivendo la data', () => {
    let smonta = () => {}

    function monta(props: Record<string, unknown> = {}) {
      const wrapper = mount(DatePicker, {
        props: {
          modelValue: '',
          digitabile: true,
          'onUpdate:modelValue': (modelValue: string) => wrapper.setProps({ modelValue }),
          ...props,
        },
        attachTo: document.body,
      })
      smonta = () => wrapper.unmount()
      return { wrapper, campo: wrapper.find('input') }
    }

    /** Un tasto alla volta in fondo al testo, come da tastiera. */
    async function scrivi(campo: ReturnType<typeof monta>['campo'], testo: string) {
      for (const carattere of testo) await campo.setValue(campo.element.value + carattere)
    }

    afterEach(() => smonta())

    it('a data completa il calendario resta aperto e il cursore resta nel campo', async () => {
      const { wrapper, campo } = monta()
      campo.element.focus()
      await popover(wrapper).vm.$emit('update:open', true)

      await scrivi(campo, '01031990')
      await flushPromises()

      expect(wrapper.props('modelValue')).toBe('1990-03-01')
      expect(popover(wrapper).props('open')).toBe(true)
      expect(document.activeElement).toBe(campo.element)
    })

    it.each([
      ['01031990', '01/03/1990'],
      ['1/3/1990', '01/03/1990'],
      ['5.12.1988', '05/12/1988'],
      ['5-1-1988', '05/01/1988'],
    ])('scrivendo %s si legge %s', async (scritto, atteso) => {
      const { campo } = monta()
      campo.element.focus()

      await scrivi(campo, scritto)

      expect(campo.element.value).toBe(atteso)
    })

    it('accetta una data incollata senza zeri', async () => {
      const { wrapper, campo } = monta()

      await campo.setValue('1/3/1990')

      expect(wrapper.props('modelValue')).toBe('1990-03-01')
    })

    it('correggendo una cifra del giorno il resto della data non si sposta', async () => {
      const { wrapper, campo } = monta({ modelValue: '1988-12-05' })
      campo.element.focus()
      await flushPromises()

      await campo.setValue('0/12/1988')
      expect(campo.element.value).toBe('0/12/1988')
      await campo.setValue('07/12/1988')

      expect(wrapper.props('modelValue')).toBe('1988-12-07')
    })

    it('arrivando da tastiera seleziona il testo, con il mouse no', async () => {
      const { campo } = monta({ modelValue: '1990-03-01' })
      const selezionato = () => campo.element.value.slice(campo.element.selectionStart!, campo.element.selectionEnd!)

      campo.element.focus()
      await flushPromises()
      expect(selezionato()).toBe('01/03/1990')

      campo.element.blur()
      await flushPromises()
      campo.element.setSelectionRange(0, 0)
      await campo.trigger('pointerdown')
      campo.element.focus()
      await flushPromises()
      expect(selezionato()).toBe('')
    })

    it('chiede di mostrare l\'errore a data completa ma non valida, e chiude il calendario che lo coprirebbe', async () => {
      const { wrapper, campo } = monta()
      campo.element.focus()
      await popover(wrapper).vm.$emit('update:open', true)

      await scrivi(campo, '3102199')
      expect(wrapper.emitted('controlla')).toBeUndefined()
      await scrivi(campo, '0')

      expect(wrapper.emitted('controlla')).toHaveLength(1)
      expect(popover(wrapper).props('open')).toBe(false)
    })

    it('una data a metà si controlla solo uscendo dal campo', async () => {
      const { wrapper, campo } = monta()
      campo.element.focus()
      await scrivi(campo, '0103')
      expect(wrapper.emitted('controlla')).toBeUndefined()

      campo.element.blur()

      expect(wrapper.emitted('controlla')).toHaveLength(1)
    })

    it('una data oltre il massimo non passa per valida, nemmeno uscendo dal campo', async () => {
      const { wrapper, campo } = monta({ max: '2026-12-26' })
      campo.element.focus()
      await scrivi(campo, '01012030')

      campo.element.blur()
      await flushPromises()

      expect(wrapper.props('modelValue')).toBe('')
      expect(campo.element.value).toBe('01/01/2030')
    })
  })
})
