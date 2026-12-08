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
import ProcessInstanceVariablesActionsGroup from '@/components/process/action-group/ProcessInstanceVariablesActionsGroup.vue'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'

const createWrapper = (props = {}) => mount(ProcessInstanceVariablesActionsGroup, {
  props,
  global: {
    components: { ActionsGroup },
    mocks: { $t: (key) => key },
    stubs: { 'b-button': BButton, 'b-dropdown': BDropdown }
  }
})

describe('ProcessInstanceVariablesActionsGroup.vue', () => {
  // A menu never holds a single action, so adding a variable is a button with its text
  it('shows adding a variable as a button when the user may add one', () => {
    const wrapper = createWrapper({ canAddVariable: true })
    expect(wrapper.find('[role="group"]').attributes('aria-label')).toBe('actionsGroup.tooltip.process-variables')
    const button = wrapper.findComponent({ name: 'CellActionButton' })
    expect(button.text()).toBe('process-instance.addVariable')
    expect(button.find('.mdi-plus').exists()).toBe(true)
  })

  it('renders nothing when the user may not add a variable', () => {
    expect(createWrapper({ canAddVariable: false }).find('[role="group"]').exists()).toBe(false)
  })

  it('emits adding a variable for the parent, which holds the dialog', async () => {
    const wrapper = createWrapper({ canAddVariable: true })
    await wrapper.findComponent({ name: 'CellActionButton' }).trigger('click')
    expect(wrapper.emitted('add-variable')).toHaveLength(1)
  })
})
