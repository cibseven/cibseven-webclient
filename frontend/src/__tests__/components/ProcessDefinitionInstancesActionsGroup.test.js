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
import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import { BButton, BDropdown } from '@cib/common-frontend'
import ProcessDefinitionInstancesActionsGroup from '@/components/process/action-group/ProcessDefinitionInstancesActionsGroup.vue'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'

const createWrapper = (props = {}) => mount(ProcessDefinitionInstancesActionsGroup, {
  props,
  global: {
    components: { ActionsGroup },
    mocks: { $t: (key) => key },
    stubs: { 'b-button': BButton, 'b-dropdown': BDropdown }
  }
})

describe('ProcessDefinitionInstancesActionsGroup.vue', () => {
  // A menu never holds a single action, so the export is an icon-only button, named by its title
  it('shows the export of the instances as an icon button when instances are loaded', () => {
    const wrapper = createWrapper({ hasInstances: true })
    expect(wrapper.find('[role="group"]').attributes('aria-label')).toBe('actionsGroup.tooltip.process-instances')
    const button = wrapper.findComponent({ name: 'CellActionButton' })
    expect(button.text()).toBe('')
    expect(button.attributes('aria-label')).toBe('process.exportInstances')
    expect(button.attributes('title')).toBe('process.exportInstances')
    expect(button.classes()).toContain('btn-link')
    expect(button.find('.mdi-download-outline').exists()).toBe(true)
  })

  // Disabled, not hidden: the instances are emptied on each reload, and the row must not reflow
  it('disables the export when there are no instances to export', async () => {
    const wrapper = createWrapper({ hasInstances: false })
    const button = wrapper.findComponent({ name: 'CellActionButton' })
    expect(button.attributes('disabled')).toBeDefined()
    await button.trigger('click')
    expect(wrapper.emitted('export-instances')).toBeUndefined()
  })

  it('emits the export of the instances for the parent, which holds them', async () => {
    const wrapper = createWrapper({ hasInstances: true })
    await wrapper.findComponent({ name: 'CellActionButton' }).trigger('click')
    expect(wrapper.emitted('export-instances')).toHaveLength(1)
  })
})
