/*
 * Copyright CIB software GmbH and/or licensed to CIB software GmbH
 * under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright
 * ownership. CIB software licenses this file to you under the Apache License,
 * Version 2.0; you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import { describe, it, expect, vi, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { Modal } from 'bootstrap'
import { BModal, BButton } from '@cib/common-frontend'
import ConfirmActionOnProcessInstanceModal from '@/components/process/modals/ConfirmActionOnProcessInstanceModal.vue'

// With the real ConfirmDialog, BModal and Bootstrap: BModal moves its element to <body> and does not
// remove it on unmount, so these tests check what stays in <body>. In jsdom, Bootstrap ends its
// transitions with a short timer, hence the waitFor. A dialog counts as shown once Bootstrap says so:
// it adds the show class when the transition starts, but ignores hide() until it ends.

const INSTANCE = { id: 'pi-1', state: 'ACTIVE', startTime: '2026-12-01T10:00:00.000+0100' }

function createWrapper() {
  return mount(ConfirmActionOnProcessInstanceModal, {
    attachTo: document.body,
    global: {
      components: { 'b-modal': BModal, 'b-button': BButton },
      mocks: { $t: key => key }
    }
  })
}

// A row of a table: its dialog goes with it
function createRow() {
  const Row = {
    components: { ConfirmActionOnProcessInstanceModal },
    props: ['shown'],
    template: '<div><div v-if="shown" class="row-content"><ConfirmActionOnProcessInstanceModal ref="confirm" /></div></div>'
  }
  return mount(Row, {
    props: { shown: true },
    attachTo: document.body,
    global: { components: { 'b-modal': BModal, 'b-button': BButton }, mocks: { $t: key => key } }
  })
}

const modals = () => document.body.querySelectorAll('.modal')
const shownModals = new WeakSet()
document.addEventListener('shown.bs.modal', ({ target }) => shownModals.add(target))
const isShown = (element) => shownModals.has(element)
const button = (text) => [...document.body.querySelectorAll('.modal button')].find(b => b.textContent.trim() === text)

describe('ConfirmActionOnProcessInstanceModal.vue', () => {
  let wrapper

  // An open dialog is closed on unmount: its timers would change <body> during the next test
  afterEach(async () => {
    wrapper?.unmount()
    wrapper = null
    await vi.waitFor(() => {
      expect(modals()).toHaveLength(0)
      expect(document.body.classList.contains('modal-open')).toBe(false)
    })
    document.body.innerHTML = ''
    document.body.className = ''
  })

  // One per row of an instances table: an unused one leaves nothing in <body>
  it('renders no dialog until it is shown', () => {
    wrapper = createWrapper()
    expect(modals()).toHaveLength(0)
  })

  it('shows the message, the instance and the OK title, and runs ok with the instance once confirmed', async () => {
    const ok = vi.fn()
    wrapper = createWrapper()
    await wrapper.vm.show({ ok, instance: INSTANCE, message: 'Stop it?', okTitle: 'Stop' })
    const [modal] = modals()
    await vi.waitFor(() => expect(isShown(modal)).toBe(true))
    expect(modal.textContent).toContain('Stop it?')
    expect(modal.textContent).toContain('pi-1')
    expect(modal.textContent).toContain('ACTIVE')
    button('Stop').click()
    expect(ok).toHaveBeenCalledWith(INSTANCE)
  })

  it.each(['confirm.ok', 'confirm.cancel'])('removes the dialog from <body> and disposes its Modal once closed with %s', async (text) => {
    wrapper = createWrapper()
    await wrapper.vm.show({ ok: vi.fn(), instance: INSTANCE, message: 'Stop it?' })
    const [modal] = modals()
    await vi.waitFor(() => expect(isShown(modal)).toBe(true))
    button(text).click()
    await vi.waitFor(() => expect(modals()).toHaveLength(0))
    expect(Modal.getInstance(modal)).toBeNull()
    expect(document.body.classList.contains('modal-open')).toBe(false)
    // and it can be shown again
    await wrapper.vm.show({ ok: vi.fn(), instance: INSTANCE, message: 'Again?' })
    await vi.waitFor(() => expect(isShown(modals()[0])).toBe(true))
    expect(modals()).toHaveLength(1)
  })

  // The row is removed with its parent element, e.g. when the action reloaded the table; the dialog's
  // element sits in <body>, so Vue does not remove it
  it('closes and removes an open dialog when it is unmounted with its parent', async () => {
    wrapper = createRow()
    await wrapper.vm.$refs.confirm.show({ ok: vi.fn(), instance: INSTANCE, message: 'Stop it?' })
    const [modal] = modals()
    await vi.waitFor(() => expect(isShown(modal)).toBe(true))
    expect(document.body.classList.contains('modal-open')).toBe(true)
    await wrapper.setProps({ shown: false })
    await vi.waitFor(() => expect(modals()).toHaveLength(0))
    expect(Modal.getInstance(modal)).toBeNull()
    expect(document.body.classList.contains('modal-open')).toBe(false)
  })

  // The dialog is closed, but its row goes before the re-render takes the dialog away
  it('removes a closed dialog when its row goes in the same tick', async () => {
    wrapper = createRow()
    await wrapper.vm.$refs.confirm.show({ ok: vi.fn(), instance: INSTANCE, message: 'Stop it?' })
    const [modal] = modals()
    await vi.waitFor(() => expect(isShown(modal)).toBe(true))
    modal.addEventListener('hidden.bs.modal', () => { wrapper?.setProps({ shown: false }) }, { once: true })
    button('confirm.cancel').click()
    await vi.waitFor(() => expect(wrapper.find('.row-content').exists()).toBe(false))
    expect(modals()).toHaveLength(0)
    expect(document.body.classList.contains('modal-open')).toBe(false)
  })
})
