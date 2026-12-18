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
import ProcessInstancesView from '@/components/process/ProcessInstancesView.vue'

describe('ProcessInstancesView', () => {
  describe('syncStatisticsWithInstances', () => {
    const viewContext = (process) => ({
      process,
      loadHistoricActivityStatisticsForInstances: vi.fn(),
      loadStatistics: vi.fn()
    })
    const sync = (ctx, filter) => ProcessInstancesView.methods.syncStatisticsWithInstances.call(ctx, filter)

    // The diagram reads running tokens from runtime, so they must not go stale while history refreshes
    it('reloads the runtime statistics together with the filtered history', () => {
      const process = { id: 'pd-1' }
      const ctx = viewContext(process)

      sync(ctx, { unfinished: true })

      expect(ctx.loadHistoricActivityStatisticsForInstances).toHaveBeenCalledWith({ processDefinitionId: 'pd-1', filter: { unfinished: true } })
      expect(ctx.loadStatistics).toHaveBeenCalledWith(process)
    })

    it('loads nothing without a process', () => {
      const ctx = viewContext(null)

      sync(ctx, {})

      expect(ctx.loadHistoricActivityStatisticsForInstances).not.toHaveBeenCalled()
      expect(ctx.loadStatistics).not.toHaveBeenCalled()
    })
  })

  // CIB7-2969: opening a definition must not start the whole-history statistics query. The tab the
  // view opens on is configurable, and the tabs that show no history badges request nothing.
  describe('defaultTab', () => {
    const defaultTab = (config, hasPlugin = false) => ProcessInstancesView.computed.defaultTab.call({
      $root: { config },
      ProcessInstancesTabsPlugin: hasPlugin ? {} : null
    })

    it('opens on the historic instances tab when nothing is configured', () => {
      expect(defaultTab({})).toBe('instances')
    })

    it('honours a configured built-in tab', () => {
      expect(defaultTab({ processDefinition: { instances: { defaultTab: 'incidents' } } })).toBe('incidents')
    })

    // The runtime tab is contributed by the EE tabs plugin, so it is only renderable with one
    it('honours a tab the tabs plugin contributes', () => {
      const config = { processDefinition: { instances: { defaultTab: 'instances-runtime' } } }
      expect(defaultTab(config, true)).toBe('instances-runtime')
    })

    // Otherwise the content area would stay empty for a tab this build cannot render
    it('falls back when the configured tab is unknown and no tabs plugin is present', () => {
      const config = { processDefinition: { instances: { defaultTab: 'instances-runtime' } } }
      expect(defaultTab(config, false)).toBe('instances')
    })
  })

  describe('syncStatisticsForActiveTab', () => {
    const context = (activeTab, overrides = {}) => ({
      activeTab,
      historicStatisticsNeeded: ProcessInstancesView.computed.historicStatisticsNeeded.call({ activeTab }),
      isInstancesView: activeTab === 'instances',
      computedFilter: { unfinished: true },
      clearHistoricActivityStatistics: vi.fn(),
      syncStatisticsWithInstances: vi.fn(),
      ...overrides
    })
    const sync = ctx => ProcessInstancesView.methods.syncStatisticsForActiveTab.call(ctx)

    it('requests nothing and drops the statistics on the runtime instances tab', () => {
      const ctx = context('instances-runtime')

      sync(ctx)

      expect(ctx.syncStatisticsWithInstances).not.toHaveBeenCalled()
      expect(ctx.clearHistoricActivityStatistics).toHaveBeenCalled()
    })

    // The incidents tab keeps the runtime counts so that every open incident is visible on it
    it('requests nothing on the incidents tab', () => {
      const ctx = context('incidents')

      sync(ctx)

      expect(ctx.syncStatisticsWithInstances).not.toHaveBeenCalled()
      expect(ctx.clearHistoricActivityStatistics).toHaveBeenCalled()
    })

    // Its table requests them with its own rows, so loading them here too would send the query twice
    it('leaves the request to the table on the historic instances tab', () => {
      const ctx = context('instances')

      sync(ctx)

      expect(ctx.syncStatisticsWithInstances).not.toHaveBeenCalled()
      expect(ctx.clearHistoricActivityStatistics).not.toHaveBeenCalled()
    })

    it('requests the statistics on a history tab that has no table of its own', () => {
      const ctx = context('calledProcessDefinitions')

      sync(ctx)

      expect(ctx.syncStatisticsWithInstances).toHaveBeenCalledWith({ unfinished: true })
    })
  })

  describe('matchedDeepLink', () => {
    it('returns the deep link entry matching the active tab', () => {
      const context = {
        activeTab: 'myExternalLinkId',
        $root: { config: { deepLinks: { processDefinition: [{ id: 'myExternalLinkId', url: 'https://external.example', type: 'tab' }] } } }
      }
      expect(ProcessInstancesView.computed.matchedDeepLink.call(context)).toEqual({ id: 'myExternalLinkId', url: 'https://external.example', type: 'tab', text: 'deepLinks.processDefinition.myExternalLinkId.title' })
    })

    it('returns undefined when the active tab is a built-in tab', () => {
      const context = { activeTab: 'instances', $root: { config: {} } }
      expect(ProcessInstancesView.computed.matchedDeepLink.call(context)).toBeUndefined()
    })

    it('returns undefined when the matching entry is a button-type link', () => {
      const context = {
        activeTab: 'myButtonLinkId',
        $root: { config: { deepLinks: { processDefinition: [{ id: 'myButtonLinkId', url: 'https://external.example', type: 'button' }] } } }
      }
      expect(ProcessInstancesView.computed.matchedDeepLink.call(context)).toBeUndefined()
    })
  })

  describe('isUnfiltered', () => {
    const unfiltered = (computedFilter, selectedActivityId = 'Fail') =>
      ProcessInstancesView.computed.isUnfiltered.call({ computedFilter, selectedActivityId })

    it.each([
      ['an empty filter', {}],
      ['only the unfinished switch on', { unfinished: true }],
      ['the unfinished switch off', { unfinished: undefined }],
      ['empty values', { editField: '', processInstanceIds: [], businessKey: null }],
      ['a switched off flag', { variableNamesIgnoreCase: false }]
    ])('is unfiltered with %s', (_, filter) => {
      expect(unfiltered(filter)).toBe(true)
    })

    // Every instance with a token in the selected activity is listed in these modes
    it.each([
      ['active', { unfinished: true, activityIdIn: ['Fail'] }],
      ['activeOrExecuted', { unfinished: true, activeOrExecutedActivityIdIn: ['Fail'] }]
    ])('is unfiltered with a selected activity in %s mode', (_, filter) => {
      expect(unfiltered(filter)).toBe(true)
    })

    it.each([
      ['a text search', { unfinished: true, editField: 'abc' }],
      ['another criterion', { withIncidents: true }],
      // Tokens still waiting in the activity belong to instances that have not executed it yet
      ['a selected activity in executed mode', { executedActivityIdIn: ['Fail'] }],
      ['a selected activity and a text search', { activityIdIn: ['Fail'], editField: 'abc' }]
    ])('is filtered with %s', (_, filter) => {
      expect(unfiltered(filter)).toBe(false)
    })

    // Typed in the search box, without a diagram selection, they narrow the instance list
    it.each([
      ['activityIdIn', { activityIdIn: ['Fail'] }],
      ['activeOrExecutedActivityIdIn', { activeOrExecutedActivityIdIn: ['Fail'] }]
    ])('is filtered with a searched %s and no selected activity', (_, filter) => {
      expect(unfiltered(filter, null)).toBe(false)
    })
  })

  describe('useRuntimeStats and runtimeActivityId', () => {
    const props = (isUnfiltered, selectedActivityId) => {
      const context = { isUnfiltered, selectedActivityId }
      return {
        useRuntimeStats: ProcessInstancesView.computed.useRuntimeStats.call(context),
        runtimeActivityId: ProcessInstancesView.computed.runtimeActivityId.call(context)
      }
    }

    it('uses runtime for every activity without filter', () => {
      expect(props(true, null)).toEqual({ useRuntimeStats: true, runtimeActivityId: null })
    })

    it('uses runtime only for the selected activity when it is the only filter', () => {
      expect(props(true, 'Fail')).toEqual({ useRuntimeStats: false, runtimeActivityId: 'Fail' })
    })

    it('uses no runtime when other criteria narrow the list', () => {
      expect(props(false, 'Fail')).toEqual({ useRuntimeStats: false, runtimeActivityId: null })
    })
  })

  describe('matchedDeepLinkParams', () => {
    it('builds process definition context and language params', () => {
      const context = {
        process: { id: 'def-1', key: 'myProcess', version: '3', versionTag: 'v3', tenantId: 'definition-tenant' },
        currentLanguage: () => 'en'
      }
      expect(ProcessInstancesView.computed.matchedDeepLinkParams.call(context)).toEqual({
        processDefinitionId: 'def-1',
        processDefinitionKey: 'myProcess',
        processDefinitionVersion: '3',
        processDefinitionVersionTag: 'v3',
        processDefinitionTenantId: 'definition-tenant',
        lang: 'en'
      })
    })
  })

  // The definition actions in ProcessDefinitionView suspend or activate the instances too
  describe('refreshInstances', () => {
    it('reloads the instances table', () => {
      const loadInstancesData = vi.fn()
      ProcessInstancesView.methods.refreshInstances.call({ $refs: { instancesTable: { loadInstancesData } } })
      expect(loadInstancesData).toHaveBeenCalledOnce()
    })

    it('does nothing while another tab is shown', () => {
      expect(() => ProcessInstancesView.methods.refreshInstances.call({ $refs: {} })).not.toThrow()
    })
  })
})
