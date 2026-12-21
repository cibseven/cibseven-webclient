/*
 * Copyright CIB software GmbH and/or licensed to CIB software GmbH
 * under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright
 * ownership. CIB software licenses this file to you under the Apache License,
 * Version 2.0; you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
import { describe, it, expect, vi, afterEach } from 'vitest'
import { mountWithDefaults } from '../support/mountWithDefaults.js'
import ProcessCard from '@/components/start-process/ProcessCard.vue'

const VIEWS = ['image-outline', 'view-comfy', 'view-module']

const createWrapper = (process, view = 'image-outline', global = {}, i18nPlugin = true) => mountWithDefaults(ProcessCard, {
  i18nPlugin,
  props: { process: { name: 'Invoice', ...process }, view, filter: '' },
  global: { ...global, stubs: { HighlightedText: { template: '<span><slot></slot></span>' } } }
})

// Captures the value the card hands to v-b-popover, i.e. the tooltip the user sees.
const tooltipOf = (process, mocks = {}) => {
  let tooltip = 'not set'
  createWrapper(process, 'image-outline', {
    mocks,
    directives: { 'b-popover': { mounted: (el, binding) => { tooltip = binding.value } } }
  }, false) // without the plugin the $t/$te mocks decide which description exists
  return tooltip
}

const favoriteButton = (wrapper) => wrapper.findAll('button').find(b => b.classes().includes('mdi'))
const startButton = (wrapper) => wrapper.findAll('button:not(.card-button)').find(b => b.text().includes('process.start'))

const imageSources = (wrapper) => wrapper.findAll('img').map(img => img.attributes('src'))

describe('ProcessCard.vue', () => {
  afterEach(() => { vi.restoreAllMocks() })

  // CIB7-1780: the backend says which keys have an image, so a card without one must not
  // request <key>.svg at all; one request per definition flooded the server with 404s.
  describe.each(VIEWS)('in the %s view', (view) => {
    it('requests the custom image only when the backend flags one', () => {
      const wrapper = createWrapper({ key: 'invoice', customImageAvailable: true }, view)

      expect(imageSources(wrapper)).toEqual(['assets/images/process/invoice.svg'])
    })

    it.each([false, undefined, null])('shows the default image without a request when the flag is %s', (flag) => {
      const wrapper = createWrapper({ key: 'invoice', customImageAvailable: flag }, view)

      const sources = imageSources(wrapper)
      expect(sources).toHaveLength(1)
      expect(sources[0]).not.toContain('assets/images/process/invoice.svg')
      expect(sources[0]).toContain('default')
    })

    // The flag can be stale (image removed after startup) or the file unreachable: the card
    // still has to end up with the default image instead of a broken one.
    it('falls back to the default image when a flagged image fails to load', async () => {
      vi.spyOn(console, 'warn').mockImplementation(() => {})
      const wrapper = createWrapper({ key: 'invoice', customImageAvailable: true }, view)

      await wrapper.find('img').trigger('error')

      const sources = imageSources(wrapper)
      expect(sources).toHaveLength(1)
      expect(sources[0]).toContain('default')
      expect(console.warn).toHaveBeenCalledWith('Invoice: image load failed')
    })

    it('emits favorite with the process when the star is clicked', async () => {
      const process = { key: 'invoice' }
      const wrapper = createWrapper(process, view)

      await favoriteButton(wrapper).trigger('click')

      expect(wrapper.emitted('favorite')).toEqual([[wrapper.props('process')]])
    })
  })

  it('gives both images the process name as alt text', () => {
    const custom = createWrapper({ key: 'invoice', customImageAvailable: true })
    const fallback = createWrapper({ key: 'invoice', customImageAvailable: false })

    expect(custom.find('img').attributes('alt')).toBe('Invoice')
    expect(fallback.find('img').attributes('alt')).toBe('Invoice')
  })

  it('emits start-process when the start button is clicked', async () => {
    const wrapper = createWrapper({ key: 'invoice' })

    await startButton(wrapper).trigger('click')

    expect(wrapper.emitted('start-process')).toEqual([[wrapper.props('process')]])
  })

  it('offers no start button for a suspended process', () => {
    const wrapper = createWrapper({ key: 'invoice', suspended: 'true' })

    expect(startButton(wrapper)).toBeUndefined()
  })

  // The overlay sits in a <transition>, whose test stub ignores v-show; its backdrop style
  // follows the same hover state and is observable.
  it('highlights the start overlay while the pointer is over the card', async () => {
    const wrapper = createWrapper({ key: 'invoice' })
    const card = wrapper.find('button.card-button')
    const overlayStyle = () => wrapper.find('div.position-absolute.py-3').attributes('style') ?? ''

    expect(overlayStyle()).not.toContain('rgba')
    await card.trigger('mouseenter')
    expect(overlayStyle()).toContain('rgba(255, 255, 255, 0.8)')
    await card.trigger('mouseleave')
    expect(overlayStyle()).not.toContain('rgba')
  })

  describe('tooltip', () => {
    it('shows the name and the description', () => {
      expect(tooltipOf({ key: 'invoice', description: 'Pays bills' }, { $te: () => false }))
        .toBe('<strong>Invoice</strong><br>Pays bills')
    })

    it('prefers a translated description over the one from the definition', () => {
      const tooltip = tooltipOf({ key: 'invoice', description: 'Pays bills' }, { $te: () => true, $t: key => `t:${key}` })

      expect(tooltip).toBe('<strong>Invoice</strong><br>t:process-descriptions.invoice')
    })

    it('shows only a long name when there is no description', () => {
      const name = 'A'.repeat(36)

      expect(tooltipOf({ key: 'invoice', name }, { $te: () => false })).toBe(`<strong>${name}</strong>`)
    })

    it('shows nothing for a short name without description', () => {
      expect(tooltipOf({ key: 'invoice' }, { $te: () => false })).toBeUndefined()
    })

    it('falls back to the key when the process has no name', () => {
      const key = 'k'.repeat(36)

      expect(tooltipOf({ key, name: undefined }, { $te: () => false })).toBe(`<strong>${key}</strong>`)
    })
  })
})
