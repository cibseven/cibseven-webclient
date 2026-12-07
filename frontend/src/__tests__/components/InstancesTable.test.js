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
import { describe, it, expect, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createStore } from 'vuex'
import InstancesTable from '@/components/process/tables/InstancesTable.vue'

describe('InstancesTable', () => {
  // The actions of a row are a ProcessInstanceActionsGroup with has-view-action, see its tests
  describe('row actions', () => {
    // FlowTable renders the actions cell of each row; the row group is a stub that records its props
    it('renders ProcessInstanceActionsGroup with "View" in each row, wired to the table', async () => {
      const instances = [
        { id: 'pi-1', state: 'ACTIVE', processDefinitionKey: 'invoice', processDefinitionVersion: 2, incidents: [] },
        { id: 'pi-2', state: 'COMPLETED', processDefinitionKey: 'invoice', processDefinitionVersion: 2, tenantId: 't1', incidents: [] }
      ]
      const process = { id: 'invoice:2:p1', key: 'invoice', version: 2 }
      const showSuccess = vi.fn()
      const store = createStore({ modules: { instances: {
        namespaced: true,
        getters: { instances: () => instances },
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
            ProcessInstanceActionsGroup: { name: 'ProcessInstanceActionsGroup', props: { instance: Object, process: Object, hasViewAction: Boolean }, template: '<button class="group-button"></button>' },
            SuccessAlert: { name: 'SuccessAlert', methods: { show: showSuccess }, template: '<div></div>' },
            BWaitingBox: true
          }
        }
      })
      const groups = wrapper.findAllComponents({ name: 'ProcessInstanceActionsGroup' })
      expect(groups).toHaveLength(2)
      expect(groups[1].props()).toEqual({ instance: instances[1], process, hasViewAction: true })

      // the row opens the instance on a click: a click on the actions must not reach it
      const onRowClick = vi.fn()
      wrapper.element.addEventListener('click', onRowClick)
      await wrapper.findAll('.group-button')[0].trigger('click')
      expect(onRowClick).not.toHaveBeenCalled()

      groups[0].vm.$emit('state-changed', 'SUSPENDED')
      expect(instances[0].state).toBe('SUSPENDED')

      expect(showSuccess).not.toHaveBeenCalled()
      groups[1].vm.$emit('instance-deleted')
      expect(wrapper.emitted('instance-deleted')).toHaveLength(1)
      expect(showSuccess).toHaveBeenCalledOnce()
      wrapper.unmount()
    })

    it('shows the new state of a suspended or activated instance in its row', () => {
      const instance = { id: 'pi-1', state: 'ACTIVE' }
      InstancesTable.methods.onStateChanged.call({}, instance, 'SUSPENDED')
      expect(instance.state).toBe('SUSPENDED')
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
