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
import { createStore } from 'vuex'
import InstancesTable from '@/components/process/tables/InstancesTable.vue'

describe('InstancesTable', () => {
  // The actions of a row are a ProcessInstanceActionsGroup with has-view-action, told whether the display is small; see its tests
  describe('row actions', () => {
    const instances = () => [
      { id: 'pi-1', state: 'ACTIVE', processDefinitionKey: 'invoice', processDefinitionVersion: 2, incidents: [] },
      { id: 'pi-2', state: 'COMPLETED', processDefinitionKey: 'invoice', processDefinitionVersion: 2, tenantId: 't1', incidents: [] }
    ]
    const process = { id: 'invoice:2:p1', key: 'invoice', version: 2 }

    // FlowTable renders the actions cell of each row; the row group is a stub that records its props
    const mountTable = (rows) => {
      const showSuccess = vi.fn()
      const store = createStore({ modules: { instances: {
        namespaced: true,
        getters: { instances: () => rows },
        actions: { loadInstances: () => [], resetInstances: () => {} }
      } } })
      const wrapper = mount(InstancesTable, {
        props: { process },
        global: {
          plugins: [store],
          mocks: {
            $t: key => key,
            $route: { query: { q: 'x' } },
            config: {}
          },
          stubs: {
            FlowTable: { props: ['items'], template: '<div><div v-for="item in items" :key="item.id"><slot name="cell(actions)" :item="item" /></div></div>' },
            ProcessInstanceActionsGroup: { name: 'ProcessInstanceActionsGroup', props: { instance: Object, process: Object, hasViewAction: Boolean, smallDisplay: Boolean }, template: '<button class="group-button"></button>' },
            SuccessAlert: { name: 'SuccessAlert', methods: { show: showSuccess }, template: '<div></div>' },
            BWaitingBox: true
          }
        }
      })
      return { wrapper, showSuccess, groups: () => wrapper.findAllComponents({ name: 'ProcessInstanceActionsGroup' }) }
    }

    it('renders ProcessInstanceActionsGroup with "View" in each row, wired to the table', async () => {
      const rows = instances()
      const { wrapper, showSuccess, groups } = mountTable(rows)
      expect(groups()).toHaveLength(2)
      expect(groups()[1].props()).toEqual({ instance: rows[1], process, hasViewAction: true, smallDisplay: false })

      // the row opens the instance on a click: a click on the actions must not reach it
      const onRowClick = vi.fn()
      wrapper.element.addEventListener('click', onRowClick)
      await wrapper.findAll('.group-button')[0].trigger('click')
      expect(onRowClick).not.toHaveBeenCalled()

      // the group shows no success message: the table shows it after each action
      expect(showSuccess).not.toHaveBeenCalled()
      groups()[0].vm.$emit('state-changed', 'SUSPENDED')
      expect(rows[0].state).toBe('SUSPENDED')
      expect(showSuccess).toHaveBeenCalledTimes(1)

      groups()[0].vm.$emit('instance-stopped')
      expect(wrapper.emitted('instance-deleted')).toHaveLength(1)
      expect(showSuccess).toHaveBeenCalledTimes(2)

      groups()[1].vm.$emit('instance-deleted')
      expect(wrapper.emitted('instance-deleted')).toHaveLength(2)
      expect(showSuccess).toHaveBeenCalledTimes(3)
      wrapper.unmount()
    })

    // jsdom has no matchMedia: a fake media query list that can change its match; SmallDisplay.test.js tests the base
    describe('on a small display', () => {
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

      it('tells the row groups, and follows a change of the display size', async () => {
        const { wrapper, groups } = mountTable(instances())
        await wrapper.vm.$nextTick()
        expect(groups().map(group => group.props('smallDisplay'))).toEqual([true, true])
        expect(groups().map(group => group.props('hasViewAction'))).toEqual([true, true])

        query.change(false)
        await wrapper.vm.$nextTick()
        expect(groups().map(group => group.props('smallDisplay'))).toEqual([false, false])
        wrapper.unmount()
      })
    })

    it('shows the new state of a suspended or activated instance in its row, and the success', () => {
      const instance = { id: 'pi-1', state: 'ACTIVE' }
      const vm = { $refs: { success: { show: vi.fn() } } }
      InstancesTable.methods.onStateChanged.call(vm, instance, 'SUSPENDED')
      expect(instance.state).toBe('SUSPENDED')
      expect(vm.$refs.success.show).toHaveBeenCalledOnce()
    })

    it('loads the list again, tells the parent and shows the success, after an instance was stopped or its history deleted', () => {
      const vm = { $emit: vi.fn(), resetPagination: vi.fn(), loadInstancesData: vi.fn(), $refs: { success: { show: vi.fn() } } }
      InstancesTable.methods.onInstanceRemoved.call(vm)
      expect(vm.$emit).toHaveBeenCalledWith('instance-deleted')
      expect(vm.resetPagination).toHaveBeenCalled()
      expect(vm.loadInstancesData).toHaveBeenCalled()
      expect(vm.$refs.success.show).toHaveBeenCalled()
    })
  })

  describe('loadInstancesData', () => {
    const context = () => ({
      process: { id: 'pd-1' },
      filter: { unfinished: true },
      maxResults: 50,
      $root: { config: {} },
      $emit: vi.fn(),
      resetInstances: vi.fn(),
      loadInstances: vi.fn().mockResolvedValue([])
    })

    it('reloads the statistics with the filter on a fresh load', async () => {
      const vm = context()
      await InstancesTable.methods.loadInstancesData.call(vm)
      expect(vm.resetInstances).toHaveBeenCalled()
      expect(vm.$emit).toHaveBeenCalledWith('load-statistics', { unfinished: true })
    })

    // Another page of the same list does not change the counts
    it('keeps the statistics when showing more', async () => {
      const vm = context()
      await InstancesTable.methods.loadInstancesData.call(vm, true)
      expect(vm.resetInstances).not.toHaveBeenCalled()
      expect(vm.$emit).not.toHaveBeenCalled()
      expect(vm.loadInstances).toHaveBeenCalledWith(expect.objectContaining({ showMore: true }))
    })
  })
})
