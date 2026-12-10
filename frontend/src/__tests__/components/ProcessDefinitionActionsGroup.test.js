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
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createRouter, createWebHashHistory } from 'vue-router'
import { BButton, BDropdown, BDropdownItem, BDropdownItemButton } from '@cib/common-frontend'
import ProcessDefinitionActionsGroup from '@/components/process/action-group/ProcessDefinitionActionsGroup.vue'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'
import { ProcessService } from '@/services.js'

vi.mock('@/services.js', async (importOriginal) => ({
  ...await importOriginal(),
  ProcessService: { suspendProcess: vi.fn() }
}))

// The dialogs of the suspend and activate actions; `ok` is what the user confirms with
const ConfirmDialog = {
  name: 'ConfirmDialog',
  emits: ['ok'],
  methods: { show: vi.fn(function() { this.shown = true }) },
  data: () => ({ shown: false }),
  template: '<div class="confirm-dialog" :data-shown="shown"><slot></slot></div>'
}
const SuccessAlert = { name: 'SuccessAlert', methods: { show: vi.fn() }, template: '<div></div>' }

const PROCESS = {
  id: 'invoice:1:p1', key: 'invoice', deploymentId: 'd1', suspended: 'false',
  resource: 'processes/invoice.bpmn'
}

// The component reads $root.config and $root.user. Mounted directly, $root is the component
// itself, so both are provided as global properties (mocks), which its proxy falls back to.
function createWrapper({ props = {}, config = {}, component = ProcessDefinitionActionsGroup } = {}) {
  return mount(component, {
    props: { process: PROCESS, ...props },
    global: {
      mocks: {
        $t: (key, params) => params ? `${key} ${JSON.stringify(params)}` : key,
        config: { modelerEnabled: true, authorizationEnabled: false, permissions: {}, ...config },
        user: { id: 'demo', authToken: 'token-1' },
        $store: { dispatch: vi.fn() }
      },
      provide: { currentLanguage: () => 'en' },
      stubs: { ConfirmDialog, SuccessAlert, ActionsGroup: { name: 'ActionsGroup', props: ['actions', 'pinnedButtons', 'inlineText', 'tooltip'], template: '<div></div>' } }
    }
  })
}

const groupProps = (wrapper) => wrapper.findComponent({ name: 'ActionsGroup' }).props()
const actions = (wrapper) => groupProps(wrapper).actions
const keys = (wrapper) => actions(wrapper).map(action => action.key)
const find = (wrapper, key) => actions(wrapper).find(action => action.key === key)
// What ActionsGroup shows: an action without `isVisible` is visible
const isShown = (action) => action.isVisible !== false
const shownKeys = (wrapper) => actions(wrapper).filter(isShown).map(action => action.key)

describe('ProcessDefinitionActionsGroup.vue', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('pins one button, shows the text of inline buttons and has a tooltip', () => {
    const wrapper = createWrapper()
    expect(groupProps(wrapper)).toMatchObject({ pinnedButtons: 1, inlineText: true, tooltip: 'actionsGroup.tooltip.process-definition' })
  })

  // SmallDisplay (tested on its own) sets smallDisplay from the window width
  it('extends SmallDisplay and shows only the icon of the pinned button on a small display', async () => {
    expect(ProcessDefinitionActionsGroup.extends.name).toBe('SmallDisplay')
    const wrapper = createWrapper()
    await wrapper.setData({ smallDisplay: true })
    expect(groupProps(wrapper)).toMatchObject({ pinnedButtons: 1, inlineText: false })
  })

  // The export of the instances is in ProcessDefinitionInstancesActionsGroup, above their table
  it('lists the actions in order: suspend, activate, download, modeler, deployment', () => {
    const wrapper = createWrapper()
    expect(keys(wrapper)).toEqual(['suspend', 'activate', 'downloadBpmn', 'openModeler', 'showDeployment'])
    // The state actions have a group of their own, so a divider separates them in the menu
    expect(actions(wrapper).map(action => action.group)).toEqual(['state', 'state', 'process', 'process', 'process'])
    // Each has a short title for the button or menu item and a tooltip that says what it does
    const texts = ['suspendProcess', 'activateProcess', 'downloadBpmn', 'openModeler', 'showDeployment']
    expect(actions(wrapper).map(action => [action.title, action.tooltip]))
      .toEqual(texts.map(text => ['process.' + text + '.title', 'process.' + text + '.tooltip']))
  })

  it.each([
    ['false', 'suspend', 'activate', 'process.suspendProcess', 'mdi-pause-circle-outline'],
    ['true', 'activate', 'suspend', 'process.activateProcess', 'mdi-play-circle-outline']
  ])('with suspended=%s offers %s and hides %s, which asks for a confirmation first', (suspended, key, hidden, text, icon) => {
    const wrapper = createWrapper({ props: { process: { ...PROCESS, suspended } } })
    expect(isShown(find(wrapper, hidden))).toBe(false)
    const action = find(wrapper, key)
    expect(isShown(action)).toBe(true)
    expect(shownKeys(wrapper)[0]).toBe(key)
    expect(action).toMatchObject({ key, title: text + '.title', tooltip: text + '.tooltip', icon })
    action.action()
    expect(ConfirmDialog.methods.show).toHaveBeenCalledOnce()
    expect(ProcessService.suspendProcess).not.toHaveBeenCalled()
  })

  // Index 0 is the activate dialog, index 1 the suspend dialog
  it.each([
    ['suspends', 1, true, 'true'],
    ['activates', 0, false, 'false']
  ])('once confirmed, %s the definition with its instances and tells the parent', async (_, dialog, suspended, stored) => {
    ProcessService.suspendProcess.mockResolvedValue()
    const wrapper = createWrapper()
    wrapper.findAllComponents({ name: 'ConfirmDialog' })[dialog].vm.$emit('ok')
    await flushPromises()
    expect(ProcessService.suspendProcess).toHaveBeenCalledWith('invoice:1:p1', suspended, true)
    expect(wrapper.vm.$store.dispatch).toHaveBeenCalledWith('setSuspended', { process: PROCESS, suspended: stored })
    expect(SuccessAlert.methods.show).toHaveBeenCalledOnce()
    expect(wrapper.emitted('state-changed')).toEqual([[suspended]])
  })

  it('names the process and its version in the confirmations', () => {
    const wrapper = createWrapper({ props: { process: { ...PROCESS, name: 'Invoice', version: 4 } } })
    const [activate, suspend] = wrapper.findAll('.confirm-dialog')
    expect(activate.text()).toContain('process.confirm.activate')
    expect(suspend.text()).toContain('process.confirm.suspend')
    expect(suspend.findAll('strong').map(strong => strong.text())).toEqual(['Invoice', '4'])
  })

  it('downloads the BPMN file with the auth token', () => {
    const location = window.location
    delete window.location
    window.location = { href: '' }
    try {
      find(createWrapper(), 'downloadBpmn').action()
      expect(window.location.href).toMatch(/\/process\/invoice:1:p1\/data\?filename=invoice\.bpmn&token=token-1$/)
    } finally {
      window.location = location
    }
  })

  it('links the modeler and the deployment as routes', () => {
    const wrapper = createWrapper()
    expect(find(wrapper, 'openModeler').action).toEqual({ name: 'modeler', query: { processId: 'invoice:1:p1', type: 'bpmn' } })
    expect(find(wrapper, 'showDeployment').action).toEqual({ path: '/seven/auth/deployments/d1' })
  })

  it.each([
    [{ modelerEnabled: true }, true],
    [{ modelerEnabled: false }, false]
  ])('shows the modeler action only when the modeler is available (%j)', (config, visible) => {
    expect(find(createWrapper({ config }), 'openModeler').isVisible).toBe(visible)
  })

  it('adds the configured deep link buttons as new-window links in their own group', () => {
    const config = { deepLinks: { processDefinition: [
      { id: 'report', type: 'button', url: 'https://example.org/report', icon: 'mdi-chart-bar' },
      { id: 'audit', type: 'button', url: 'https://example.org/audit', target: 'audit' },
      { id: 'tab', type: 'tab', url: 'https://example.org/tab' }
    ] } }
    const wrapper = createWrapper({ config })
    expect(keys(wrapper)).toEqual(['suspend', 'activate', 'downloadBpmn', 'openModeler', 'showDeployment', 'deepLink-report', 'deepLink-audit'])
    // The parameters come from the process and the language; the ones without a value are left out
    const url = 'https://example.org/report?processDefinitionId=invoice%3A1%3Ap1&processDefinitionKey=invoice&lang=en'
    expect(find(wrapper, 'deepLink-report')).toEqual({
      key: 'deepLink-report', title: 'report', icon: 'mdi-chart-bar', group: 'deepLinks', action: url, target: '_blank',
      tooltip: `deepLink.tooltip ${JSON.stringify({ text: 'report', url })}`
    })
    expect(find(wrapper, 'deepLink-audit')).toMatchObject({
      icon: 'mdi-checkbox-marked-circle-plus-outline', target: 'audit'
    })
  })

  // A wrapping component (EE's ProcessDefinitionActionsGroupEE) adds its actions and what they need
  it('adds the extra actions of a wrapping component after the CE ones and the deep links', () => {
    const config = { deepLinks: { processDefinition: [{ id: 'report', type: 'button', url: 'https://example.org/report' }] } }
    const extra = { key: 'correlate', title: 'Correlate', action: vi.fn() }
    const wrapper = createWrapper({ config, props: { extraActions: [extra] } })
    expect(keys(wrapper)).toEqual(['suspend', 'activate', 'downloadBpmn', 'openModeler', 'showDeployment', 'deepLink-report', 'correlate'])
    expect(find(wrapper, 'correlate')).toEqual(extra)
  })

  it('renders the default slot, for what the extra actions need', () => {
    const wrapper = mount(ProcessDefinitionActionsGroup, {
      props: { process: PROCESS },
      slots: { default: '<div class="extra-dialog"></div>' },
      global: {
        mocks: { $t: key => key, config: {}, user: { id: 'demo' } },
        provide: { currentLanguage: () => 'en' },
        stubs: { ConfirmDialog, SuccessAlert, ActionsGroup: true }
      }
    })
    expect(wrapper.find('.extra-dialog').exists()).toBe(true)
  })

  // With the real ActionsGroup: nothing is pinned, so all actions are in the menu
  it('pins the state action as a button and renders the other actions in the menu', () => {
    const router = createRouter({ history: createWebHashHistory(), routes: [
      { path: '/', component: { template: '<div></div>' } },
      { path: '/modeler', name: 'modeler', component: { template: '<div></div>' } },
      { path: '/seven/auth/deployments/:id', component: { template: '<div></div>' } }
    ] })
    const wrapper = mount(ProcessDefinitionActionsGroup, {
      props: { process: PROCESS },
      global: {
        plugins: [router],
        components: { ActionsGroup },
        mocks: { $t: (key) => key, config: { modelerEnabled: true, authorizationEnabled: false, permissions: {} }, user: { id: 'demo' } },
        provide: { currentLanguage: () => 'en' },
        stubs: { ConfirmDialog, SuccessAlert, 'b-button': BButton, 'b-dropdown': BDropdown, 'b-dropdown-item': BDropdownItem,
          'b-dropdown-item-button': BDropdownItemButton }
      }
    })
    expect(wrapper.findAllComponents({ name: 'CellActionButton' }).map(button => button.text())).toEqual(['process.suspendProcess.title'])
    expect(wrapper.find('.actions-group-menu > button').text()).toBe('actionsGroup.actions')
    expect(wrapper.findAll('[role="menuitem"]').map(item => item.text()))
      .toEqual(['process.downloadBpmn.title', 'process.openModeler.title', 'process.showDeployment.title'])
    wrapper.unmount()
  })
})
