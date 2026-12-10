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
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { isMobile } from '@/utils/init.js'
import SmallDisplay, { SMALL_DISPLAY_QUERY } from '@/components/common-components/SmallDisplay.js'

vi.mock('@/utils/init.js', () => ({ isMobile: vi.fn(() => false) }))

// A component that extends the base, as InstancesTable does
const Component = {
  extends: SmallDisplay,
  template: '<div>{{ smallDisplay }}</div>'
}

describe('SmallDisplay', () => {
  it('uses Bootstrap\'s md breakpoint', () => {
    expect(SMALL_DISPLAY_QUERY).toBe('(max-width: 767.98px)')
  })

  it('stays false where the browser has no matchMedia', () => {
    const wrapper = mount(Component)
    expect(wrapper.vm.smallDisplay).toBe(false)
    wrapper.unmount()
  })

  it('is true on a mobile device without asking matchMedia', () => {
    isMobile.mockReturnValueOnce(true)
    window.matchMedia = vi.fn()
    const wrapper = mount(Component)
    expect(wrapper.vm.smallDisplay).toBe(true)
    expect(window.matchMedia).not.toHaveBeenCalled()
    wrapper.unmount()
    delete window.matchMedia
  })

  // jsdom has no matchMedia: a fake media query list that can change its match
  describe('with matchMedia', () => {
    let query
    beforeEach(() => {
      query = {
        matches: true,
        listeners: [],
        addEventListener: vi.fn((type, listener) => query.listeners.push(listener)),
        removeEventListener: vi.fn(),
        change(matches) { query.matches = matches; query.listeners.forEach(listener => listener(query)) }
      }
      window.matchMedia = vi.fn(() => query)
    })
    afterEach(() => {
      delete window.matchMedia
    })

    it('is true below the breakpoint when mounted', () => {
      const wrapper = mount(Component)
      expect(window.matchMedia).toHaveBeenCalledWith(SMALL_DISPLAY_QUERY)
      expect(wrapper.vm.smallDisplay).toBe(true)
      wrapper.unmount()
    })

    it('is false at or above the breakpoint when mounted', () => {
      query.matches = false
      const wrapper = mount(Component)
      expect(wrapper.vm.smallDisplay).toBe(false)
      wrapper.unmount()
    })

    it('follows a change of the window size', async () => {
      const wrapper = mount(Component)
      query.change(false)
      await wrapper.vm.$nextTick()
      expect(wrapper.text()).toBe('false')
      query.change(true)
      await wrapper.vm.$nextTick()
      expect(wrapper.text()).toBe('true')
      wrapper.unmount()
    })

    it('stops listening when unmounted', () => {
      const wrapper = mount(Component)
      wrapper.unmount()
      expect(query.removeEventListener).toHaveBeenCalledWith('change', query.listeners[0])
    })

    it('keeps the mounted hook of the component that extends it', () => {
      const mounted = vi.fn()
      const wrapper = mount({ ...Component, mounted })
      expect(mounted).toHaveBeenCalledOnce()
      expect(wrapper.vm.smallDisplay).toBe(true)
      wrapper.unmount()
    })
  })
})
