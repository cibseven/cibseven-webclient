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
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import { createRouter, createWebHashHistory } from 'vue-router'
import { BButton, BDropdown, BDropdownItem, BDropdownItemButton } from '@cib/common-frontend'
import ProcessInstanceActionsGroup from '@/components/process/action-group/ProcessInstanceActionsGroup.vue'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'
import { ProcessService, HistoryService } from '@/services.js'

vi.mock('@/services.js', async (importOriginal) => ({
  ...await importOriginal(),
  ProcessService: { suspendInstance: vi.fn(), stopInstance: vi.fn() },
  HistoryService: { deleteProcessInstanceFromHistory: vi.fn() }
}))

const PROCESS = { id: 'invoice:2:p1', key: 'invoice', version: 2 }
const ACTIVE = { id: 'pi1', state: 'ACTIVE', businessKey: 'ORDER-1' }

// ConfirmActionOnProcessInstanceModal: the test confirms by calling `ok` with the instance, as the modal does
const confirm = { show: vi.fn() }
const ConfirmModal = { name: 'ConfirmActionOnProcessInstanceModal', methods: { show: (params) => confirm.show(params) }, template: '<div></div>' }
const SuccessAlert = { name: 'SuccessAlert', methods: { show: vi.fn() }, template: '<div></div>' }
const confirmLast = () => {
  const params = confirm.show.mock.calls.at(-1)[0]
  return params.ok(params.instance)
}

// The component reads $root.config. Mounted directly, $root is the component itself, so the
// config is provided as a global property (mock), which its proxy falls back to.
function createWrapper({ instance = ACTIVE, config = {}, component = ProcessInstanceActionsGroup } = {}) {
  return mount(component, {
    props: { instance, process: PROCESS },
    global: {
      mocks: {
        $t: (key, params) => params ? `${key} ${JSON.stringify(params)}` : key,
        $router: { push: vi.fn() },
        user: { id: 'demo', permissions: {} }, config: { authorizationEnabled: false, permissions: {}, ...config }
      },
      provide: { currentLanguage: () => 'en' },
      stubs: {
        ConfirmActionOnProcessInstanceModal: ConfirmModal, SuccessAlert,
        ActionsGroup: { name: 'ActionsGroup', props: ['actions', 'pinnedButtons', 'inlineText', 'tooltip'], template: '<div></div>' }
      }
    }
  })
}

const groupProps = (wrapper) => wrapper.findComponent({ name: 'ActionsGroup' }).props()
const actions = (wrapper) => groupProps(wrapper).actions
const find = (wrapper, key) => actions(wrapper).find(action => action.key === key)
// What ActionsGroup shows: the actions whose isVisible is not set or true
const visibleKeys = (wrapper) => actions(wrapper)
  .filter(action => typeof action.isVisible !== 'function' || action.isVisible())
  .map(action => action.key)

// The permission checks of permissionsMixin, replaced by the component's own methods
const withPermissions = (permissions) => ({
  ...ProcessInstanceActionsGroup,
  methods: { ...ProcessInstanceActionsGroup.methods, ...permissions }
})

describe('ProcessInstanceActionsGroup.vue', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('pins no button, shows the text of inline buttons and has a tooltip', () => {
    expect(groupProps(createWrapper())).toMatchObject({ pinnedButtons: 0, inlineText: true, tooltip: 'actionsGroup.tooltip.process-instance' })
  })

  // A history instance has a state; a runtime one only `suspended` and `ended`
  it.each([
    ['an active history instance', { id: 'pi1', state: 'ACTIVE' }, ['suspendInstance', 'stopInstance']],
    ['a suspended history instance', { id: 'pi1', state: 'SUSPENDED' }, ['activateInstance', 'stopInstance']],
    ['a completed instance', { id: 'pi1', state: 'COMPLETED' }, ['deleteHistoryInstance']],
    ['an externally terminated instance', { id: 'pi1', state: 'EXTERNALLY_TERMINATED' }, ['deleteHistoryInstance']],
    ['an internally terminated instance', { id: 'pi1', state: 'INTERNALLY_TERMINATED' }, ['deleteHistoryInstance']],
    ['an active runtime instance', { id: 'pi1', suspended: false, ended: false }, ['suspendInstance', 'stopInstance']],
    ['a suspended runtime instance', { id: 'pi1', suspended: true, ended: false }, ['activateInstance', 'stopInstance']],
    ['an ended runtime instance', { id: 'pi1', suspended: false, ended: true }, ['deleteHistoryInstance']]
  ])('offers for %s: %j', (_, instance, keys) => {
    expect(visibleKeys(createWrapper({ instance }))).toEqual(keys)
  })

  it('puts all its own actions in one group', () => {
    expect(actions(createWrapper()).map(action => action.group)).toEqual(['instance', 'instance', 'instance'])
  })

  it.each([
    ['suspend or activate', { canSuspendProcessInstance: () => false }, ['stopInstance']],
    ['delete the instance', { canDeleteRuntimeProcessInstance: () => false }, ['suspendInstance']]
  ])('hides what the user may not do: %s', (_, permissions, keys) => {
    expect(visibleKeys(createWrapper({ component: withPermissions(permissions) }))).toEqual(keys)
  })

  it('hides the deletion of the history without the permission', () => {
    const component = withPermissions({ canDeleteHistoryProcessInstance: () => false })
    expect(visibleKeys(createWrapper({ component, instance: { id: 'pi1', state: 'COMPLETED' } }))).toEqual([])
  })

  it('checks the permissions for this instance and its definition', () => {
    const canSuspendProcessInstance = vi.fn(() => true)
    const canDeleteRuntimeProcessInstance = vi.fn(() => true)
    visibleKeys(createWrapper({ component: withPermissions({ canSuspendProcessInstance, canDeleteRuntimeProcessInstance }) }))
    expect(canSuspendProcessInstance).toHaveBeenCalledWith('pi1', 'invoice')
    expect(canDeleteRuntimeProcessInstance).toHaveBeenCalledWith('pi1', 'invoice')
  })

  it.each([
    ['suspends', ACTIVE, 'suspendInstance', 'process-instance.confirm.suspend', 'process-instance.jobDefinitions.suspend', true, 'SUSPENDED'],
    ['activates', { id: 'pi1', state: 'SUSPENDED' }, 'activateInstance', 'process-instance.confirm.activate', 'process-instance.jobDefinitions.activate', false, 'ACTIVE']
  ])('%s the instance once confirmed and tells the new state', async (_, instance, key, message, okTitle, suspended, state) => {
    ProcessService.suspendInstance.mockResolvedValue()
    const wrapper = createWrapper({ instance })

    find(wrapper, key).action()
    expect(confirm.show).toHaveBeenCalledWith(expect.objectContaining({ instance, message, okTitle }))
    expect(ProcessService.suspendInstance).not.toHaveBeenCalled()
    await confirmLast()

    expect(ProcessService.suspendInstance).toHaveBeenCalledWith('pi1', suspended)
    expect(SuccessAlert.methods.show).toHaveBeenCalledOnce()
    expect(wrapper.emitted('state-changed')).toEqual([[state]])
  })

  it('stops the instance once confirmed and tells the parent', async () => {
    ProcessService.stopInstance.mockResolvedValue()
    const wrapper = createWrapper()

    find(wrapper, 'stopInstance').action()
    expect(confirm.show).toHaveBeenCalledWith(expect.objectContaining({
      message: 'process-instance.confirm.stopInstance', okTitle: undefined
    }))
    await confirmLast()

    expect(ProcessService.stopInstance).toHaveBeenCalledWith('pi1')
    expect(SuccessAlert.methods.show).toHaveBeenCalledOnce()
    expect(wrapper.emitted('instance-stopped')).toHaveLength(1)
  })

  // The instance is gone, so its page cannot stay open
  it.each([
    [undefined, { tab: 'instances' }],
    ['t1', { tenantId: 't1', tab: 'instances' }]
  ])('deletes the history once confirmed and opens the instances of the definition (tenant %s)', async (tenantId, query) => {
    HistoryService.deleteProcessInstanceFromHistory.mockResolvedValue()
    const wrapper = mount(ProcessInstanceActionsGroup, {
      props: { instance: { id: 'pi1', state: 'COMPLETED' }, process: { ...PROCESS, tenantId } },
      global: {
        mocks: { $t: key => key, $router: { push: vi.fn() }, user: { id: 'demo', permissions: {} }, config: { authorizationEnabled: false, permissions: {} } },
        provide: { currentLanguage: () => 'en' },
        stubs: { ConfirmActionOnProcessInstanceModal: ConfirmModal, SuccessAlert,
          ActionsGroup: { name: 'ActionsGroup', props: ['actions'], template: '<div></div>' } }
      }
    })

    find(wrapper, 'deleteHistoryInstance').action()
    expect(confirm.show).toHaveBeenCalledWith(expect.objectContaining({
      message: 'process-instance.confirm.deleteHistoryInstance', okTitle: 'confirm.delete'
    }))
    await confirmLast()
    await flushPromises()

    expect(HistoryService.deleteProcessInstanceFromHistory).toHaveBeenCalledWith('pi1')
    expect(wrapper.emitted('instance-deleted')).toHaveLength(1)
    expect(wrapper.vm.$router.push).toHaveBeenCalledWith({ path: '/seven/auth/process/invoice/2', query })
  })

  it('adds the configured instance deep link buttons as new-window links in their own group', () => {
    const config = { deepLinks: { processInstance: [
      { id: 'audit', type: 'button', url: 'https://example.org/audit', icon: 'mdi-chart-bar' },
      { id: 'report', type: 'button', url: 'https://example.org/report', target: 'report' },
      { id: 'tab', type: 'tab', url: 'https://example.org/tab' }
    ] } }
    const wrapper = createWrapper({ config })
    expect(visibleKeys(wrapper)).toEqual(['suspendInstance', 'stopInstance', 'deepLink-audit', 'deepLink-report'])
    // The parameters come from the instance, its definition and the language
    const url = 'https://example.org/audit?processInstanceId=pi1&businessKey=ORDER-1&processDefinitionId=invoice%3A2%3Ap1' +
      '&processDefinitionKey=invoice&processDefinitionVersion=2&lang=en'
    expect(find(wrapper, 'deepLink-audit')).toEqual({
      key: 'deepLink-audit', title: 'audit', icon: 'mdi-chart-bar', group: 'deepLinks', action: url, target: '_blank',
      tooltip: `deepLink.tooltip ${JSON.stringify({ text: 'audit', url })}`
    })
    expect(find(wrapper, 'deepLink-report')).toMatchObject({ icon: 'mdi-checkbox-marked-circle-plus-outline', target: 'report' })
  })

  describe('ProcessInstanceActionsPlugin extension point', () => {
    const pluginAction = { key: 'modify', title: 'Modify', action: vi.fn() }
    const groupedAction = { key: 'own', title: 'Own group', group: 'custom', action: vi.fn() }
    const Plugin = {
      name: 'ProcessInstanceActionsPlugin',
      props: ['instance', 'process'],
      emits: ['actions'],
      mounted() { this.$emit('actions', [pluginAction, groupedAction]) },
      template: '<div class="plugin-dialogs">{{ instance.id }} {{ process.key }}</div>'
    }
    const withPlugin = {
      ...ProcessInstanceActionsGroup,
      components: { ...ProcessInstanceActionsGroup.components, ProcessInstanceActionsPlugin: Plugin }
    }

    it('renders the plugin with the instance and the process and puts its actions before the deep links', async () => {
      const config = { deepLinks: { processInstance: [{ id: 'audit', type: 'button', url: 'https://example.org/audit' }] } }
      const wrapper = createWrapper({ component: withPlugin, config })
      await nextTick()
      expect(wrapper.find('.plugin-dialogs').text()).toBe('pi1 invoice')
      expect(visibleKeys(wrapper)).toEqual(['suspendInstance', 'stopInstance', 'modify', 'own', 'deepLink-audit'])
      // A plugin action without a group gets its own, so a divider separates it from the built-in ones
      expect(find(wrapper, 'modify').group).toBe('plugin')
      expect(find(wrapper, 'own').group).toBe('custom')
    })

    it('renders no plugin when none is added', () => {
      expect(createWrapper().find('.plugin-dialogs').exists()).toBe(false)
    })
  })

  // With the real ActionsGroup: nothing is pinned, so both actions are in the menu
  it('renders the state action and the stop action in the menu', () => {
    const router = createRouter({ history: createWebHashHistory(), routes: [{ path: '/', component: { template: '<div></div>' } }] })
    const wrapper = mount(ProcessInstanceActionsGroup, {
      props: { instance: ACTIVE, process: PROCESS },
      global: {
        plugins: [router],
        components: { ActionsGroup },
        mocks: { $t: (key) => key, user: { id: 'demo', permissions: {} }, config: { authorizationEnabled: false, permissions: {} } },
        provide: { currentLanguage: () => 'en' },
        stubs: { ConfirmActionOnProcessInstanceModal: ConfirmModal, SuccessAlert,
          'b-button': BButton, 'b-dropdown': BDropdown, 'b-dropdown-item': BDropdownItem,
          'b-dropdown-item-button': BDropdownItemButton }
      }
    })
    expect(wrapper.find('.actions-group-button').exists()).toBe(false)
    expect(wrapper.find('.actions-group-menu > button').text()).toBe('actionsGroup.actions')
    expect(wrapper.findAll('[role="menuitem"]').map(item => item.text()))
      .toEqual(['process.suspendInstance', 'process.stopInstance'])
    wrapper.unmount()
  })
})
