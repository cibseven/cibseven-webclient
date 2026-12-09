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
import { mount } from '@vue/test-utils'
import { describe, it, expect, vi } from 'vitest'
import { i18n } from '@/i18n'
import { moment } from '@/globals.js'
import FilterModal from '@/components/task/filter/FilterModal.vue'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

// Renders the modal content, so the criteria table can be checked
const ModalStub = {
  name: 'BModal',
  template: '<div><slot /></div>',
  methods: { show: () => {}, hide: () => {} }
}

function getWrapper({ selected = {}, renderModal = false } = {}) {
  const mockStore = {
    state: {
      filter: {
        selected: {
          id: 'mock-id',
          name: 'mock-name',
          properties: {
            priority: 'high'
          },
          ...selected
        },
        list: []
      },
      user: {
        searchUsers: []
      }
    },
  }

  const translations = JSON.parse(
    // eslint-disable-next-line no-undef
    readFileSync(resolve(__dirname, '../assets/translations_en.json'), 'utf-8')
  )

  i18n.global.locale = 'en'
  i18n.global.setLocaleMessage('en', translations)

  const wrapper = mount(FilterModal, {
    props: {
    },
    global: {
      stubs: {
        'router-link': true,
        'b-waiting-box': true,
        'apexchart': true,
        'b-form-input': true,
        'b-form-group': true,
        'b-form-select-option': true,
        'b-form-select': true,
        'b-button': true,
        'b-form-checkbox': true,
        'b-modal': renderModal ? ModalStub : true,
        'b-badge': true
      },
      plugins: [i18n],
      mocks: {
        $store: mockStore
      }
    },
  })
  return wrapper
}
describe('FilterModal', () => {
  // Tests for fixLike
  it.each([
    ['prop', 'val', 'val'],                     // non-LIKE key, return as-is
    ['prop', '%', '%'],                         // non-LIKE key, preserve wildcard

    ['like', 'val', 'val'],                     // lowercase "like", treated literally
    ['LIKE', 'val', 'val'],                     // uppercase "LIKE", no wrapping if not "Like"
    ['LIKE', '100%', '100%'],                   // already wildcarded
    ['LiKe', 'mixedCase', 'mixedCase'],         // mixed casing not matched exactly

    ['Like', '0', '%0%'],                       // LIKE key, numeric string
    ['Like', 'val', '%val%'],                   // LIKE key, wrap normally
    ['Like', '%50', '%50%'],
    ['Like', '%', '%'],                         // LIKE key, just wildcard — no double wrap
  ])('fixLike("%s", "%s") → "%s"', (key, value, expected) => {
    const wrapper = getWrapper()
    expect(wrapper.vm.fixLike(key, value)).toBe(expected)
  })

  // Tests for unfixLike
  it.each([
    ['prop', 'val', 'val'],                     // non-LIKE key, return as-is
    ['prop', '%', '%'],
    ['prop', '%val%', '%val%'],                 // wildcard pattern not removed

    ['like', 'val', 'val'],                     // non-matching key casing
    ['LIKE', 'val', 'val'],
    ['Like', 'val', 'val'],                     // LIKE key, no wildcards

    ['Like', '%val%', 'val'],                   // LIKE key, full wildcard match
    ['Like', 'abc%', 'abc'],                    // end only → unwrapped
    ['Like', '%abc', 'abc'],                    // start only → unwrapped

    ['Like', '%', ''],                          // special case: only wildcard
    ['Like', '%%', ''],                         // double wildcard
    ['Like', '%0%', '0'],                       // numeric value inside wildcards
    ['Like', '%value%', 'value'],               // typical case
    ['Like', '%   %', '   '],                   // space between wildcards
  ])('unfixLike("%s", "%s") → "%s"', (key, value, expected) => {
    const wrapper = getWrapper()
    expect(wrapper.vm.unfixLike(key, value)).toBe(expected)
  })

  // Round-trip tests: unfixLike(fixLike(...)) === original
  describe('Round-trip', () => {
    const keys = ['prop', 'like', 'LIKE', 'Like']
    const values = ['', '   ', 'val', '0', '100', 'your name']

    describe.each(keys)('Round-trip fixLike/unfixLike for key: "%s"', (key) => {
      it.each(values)('value: "%s"', (value) => {
        const wrapper = getWrapper()
        const fixed = wrapper.vm.fixLike(key, value)
        const unfixed = wrapper.vm.unfixLike(key, fixed)
        expect(unfixed).toBe(value)
      })
    })

    it('special cases', () => {
      const wrapper = getWrapper()
      const key = 'Like'
      expect(wrapper.vm.unfixLike(key, wrapper.vm.fixLike(key, '%'))).toBe('')
      expect(wrapper.vm.unfixLike(key, wrapper.vm.fixLike(key, '%val%'))).toBe('val')
    })
  })
  it('emits new-filter-tasks-count after successfully creating a filter', async () => {
  const dispatch = vi.fn().mockResolvedValue({
    id: 'new-filter-id',
    properties: {}
  })

  const wrapper = getWrapper()
  wrapper.vm.$store.dispatch = dispatch
  wrapper.vm.mode = 'create'
  wrapper.vm.$refs.filterHandler.hide = vi.fn()
  await wrapper.vm.createFilter()
  expect(wrapper.emitted('new-filter-tasks-count')).toHaveLength(1)
})

  describe('multi-value criteria (backend String[] fields)', () => {
    const config = JSON.parse(
      // eslint-disable-next-line no-undef
      readFileSync(resolve(__dirname, '../../public/config.json'), 'utf-8')
    )
    // FilterCriterias.java declares these as String[]; a plain string makes POST /filter fail with a 500
    const arrayKeys = ['candidateGroups', 'processDefinitionKeyIn', 'activityInstanceIdIn', 'assigneeIn',
      'taskDefinitionKeyIn', 'tenantIdIn']

    it.each(arrayKeys)('config.json declares "%s" as type array', (key) => {
      expect(config.filters.find(filter => filter.key === key).type).toBe('array')
    })

    it('splits candidateGroups into an array when the criteria is added', () => {
      const wrapper = getWrapper()
      wrapper.vm.criterias = config.filters.map(filter => ({ value: filter.key, type: filter.type }))
      wrapper.vm.selectedCriteriaKey = 'candidateGroups'
      wrapper.vm.selectCriteria('candidateGroups')
      wrapper.vm.selectedCriteriaValue = 'a, b,c'
      wrapper.vm.addCriteria()
      expect(wrapper.vm.criteriasToAdd[0].value).toEqual(['a', 'b', 'c'])
    })
  })

  describe('process variables criteria (CIB7-3050)', () => {
    const processVariables = [
      { name: 'market', operator: 'eq', value: 'FR' },
      { name: 'amount', operator: 'gt', value: '2000' }
    ]

    it.each([
      ['eq', '='],
      ['neq', '≠'],
      ['gt', '>'],
      ['gteq', '>='],
      ['lt', '<'],
      ['lteq', '<='],
    ])('getOperatorLabel("%s") → "%s"', (operator, expected) => {
      const wrapper = getWrapper()
      expect(wrapper.vm.getOperatorLabel(operator)).toBe(expected)
    })

    it('falls back to the raw operator when it is unknown', () => {
      const wrapper = getWrapper()
      expect(wrapper.vm.getOperatorLabel('like')).toBe('like')
      expect(wrapper.vm.getOperatorLabel(undefined)).toBe('')
    })

    it('lists a saved process variables criterion when an existing filter is edited', async () => {
      const wrapper = getWrapper({ selected: { query: { processVariables } }, renderModal: true })
      wrapper.vm.$root.config = { filters: [{ key: 'processVariables', type: 'variable' }] }
      wrapper.vm.showFilterDialog('edit')
      await wrapper.vm.$nextTick()

      expect(wrapper.vm.criteriasToAdd).toEqual([
        { key: 'processVariables', name: 'Process variables', value: processVariables }
      ])
      const rows = wrapper.findAll('.d-flex.gap-1').map(row => row.findAll('span').map(span => span.text()))
      expect(rows).toEqual([
        ['market', '=', 'FR'],
        ['amount', '>', '2000']
      ])
    })

    it('lists a process variables criterion added in the dialog', async () => {
      const wrapper = getWrapper({ renderModal: true })
      wrapper.vm.criterias = [{ value: 'processVariables', type: 'variable' }]
      wrapper.vm.selectedCriteriaKey = 'processVariables'
      wrapper.vm.selectCriteria('processVariables')
      wrapper.vm.selectedCriteriaVariable = [{ name: 'market', operator: 'eq', value: 'FR' }]
      wrapper.vm.addCriteria()
      await wrapper.vm.$nextTick()

      const rows = wrapper.findAll('.d-flex.gap-1').map(row => row.findAll('span').map(span => span.text()))
      expect(rows).toEqual([['market', '=', 'FR']])
    })
  })

  describe('date criteria', () => {
    const addDate = (wrapper, key, value) => {
      wrapper.vm.criterias = [{ value: key, type: 'text' }]
      wrapper.vm.selectedCriteriaKey = key
      wrapper.vm.selectCriteria(key)
      wrapper.vm.selectedCriteriaValue = value
      wrapper.vm.addCriteria()
    }

    it('converts a typed date into the engine format when the criteria is added', () => {
      const wrapper = getWrapper()
      addDate(wrapper, 'dueAfter', '2026.03.03')
      expect(wrapper.vm.criteriasToAdd[0].value).toMatch(/^2026-03-03T00:00:00\.000[+-]\d{4}$/)
      expect(wrapper.vm.invalidDateValue).toBe(false)
    })

    it('does not add a criteria with an unparsable date and flags it', () => {
      const wrapper = getWrapper()
      addDate(wrapper, 'dueAfter', 'tomorrow')
      expect(wrapper.vm.criteriasToAdd).toEqual([])
      expect(wrapper.vm.invalidDateValue).toBe(true)
    })

    it('shows today\'s date in the invalid date hint instead of fixed values', () => {
      const wrapper = getWrapper()
      const hint = wrapper.vm.$t('nav-bar.filters.invalidDate', wrapper.vm.dateExamples())
      expect(hint).toContain(moment().format('YYYY-MM-DD'))
      expect(hint).toContain(moment().format('DD.MM.YYYY'))
      expect(hint).not.toMatch(/[{}]/)
    })

    it('leaves non-date criteria untouched', () => {
      const wrapper = getWrapper()
      addDate(wrapper, 'name', '2026.03.03')
      expect(wrapper.vm.criteriasToAdd[0].value).toBe('2026.03.03')
    })

    it('converts the date when an edited criteria is saved', () => {
      const wrapper = getWrapper()
      wrapper.vm.criteriasToAdd = [{ key: 'dueBefore', value: 'x' }]
      wrapper.vm.criteriaEdited = { key: 'dueBefore', rowIndex: 0 }
      wrapper.vm.selectedCriteriaKey = 'dueBefore'
      wrapper.vm.selectedCriteriaValue = '03.03.2026 14:30'
      wrapper.vm.updateCriteria()
      expect(wrapper.vm.criteriasToAdd[0].value).toMatch(/^2026-03-03T14:30:00\.000[+-]\d{4}$/)
    })
  })
})
