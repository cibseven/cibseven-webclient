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
import { describe, it, expect, afterEach, vi, beforeAll, beforeEach } from 'vitest'
import BpmnViewer from '@/components/process/BpmnViewer.vue'
import { HistoryService } from '@/services.js'

// Mock bpmn-js NavigatedViewer - it requires a DOM canvas and is not relevant here
vi.mock('bpmn-js/lib/NavigatedViewer', () => {
  return {
    // A function, not an arrow: the component constructs it with new
    default: vi.fn().mockImplementation(function() {
      return {
        on: vi.fn(),
        destroy: vi.fn(),
        importXML: vi.fn(() => Promise.resolve()),
        get: vi.fn()
      }
    })
  }
})

const getBadgeOverlayHtml = (number, classes, type, activityId) => {
  return BpmnViewer.methods.getBadgeOverlayHtml.call(
    { $t: (key) => key },
    number,
    classes,
    type,
    activityId
  )
}

describe('BpmnViewer - getBadgeOverlayHtml number formatting', () => {
  beforeAll(() => {
    localStorage.removeItem('cibseven:preferences:shortenBadgeNumbers')
  })

  afterEach(() => {
    localStorage.setItem('cibseven:preferences:shortenBadgeNumbers', 'true')
  })

  it('abbreviates large numbers when shortenBadgeNumbers is not set (default true)', () => {
    const html = getBadgeOverlayHtml(1500, 'bg-info', 'runningInstances', 'act1')
    expect(html).toContain('2K')
    expect(html).not.toContain('1500')
  })

  it.each([
    [1500, '2K', '1500'],
    [1499, '1K', '1499'],
    [1500000, '2M', '1500000']
  ])('abbreviates large numbers when shortenBadgeNumbers is "true" (%i -> %s)', (number, expected, notExpected) => {
    const html = getBadgeOverlayHtml(number, 'bg-info', 'runningInstances', 'act1')
    expect(html).toContain(expected)
    expect(html).not.toContain(notExpected)
  })

  it('shows full numbers below 1000 regardless of preference', () => {
    const html = getBadgeOverlayHtml(42, 'bg-info', 'runningInstances', 'act1')
    expect(html).toContain('42')
  })
})

describe('BpmnViewer - getBadgeOverlayHtml numbers not formatting', () => {
  beforeEach(() => {
    localStorage.setItem('cibseven:preferences:shortenBadgeNumbers', 'false') // Ensure full number for easier testing
  })

  it('shows full numbers below 1000 regardless of preference', () => {
    const html = getBadgeOverlayHtml(42, 'bg-info', 'runningInstances', 'act1')
    expect(html).toContain('42')
  })
  
  it.each([
    [1500, '1500', '1.5K'],
    [1500000, '1500000', '2M'],
    [1499, '1499', '1K']
  ])('shows full numbers when shortenBadgeNumbers is "false" (%i)', (number, expected, notExpected) => {
    const html = getBadgeOverlayHtml(number, 'bg-info', 'runningInstances', 'act1')
    expect(html).toContain(expected)
    expect(html).not.toContain(notExpected)
  })
})

/**
 * Exercise BpmnViewer's own logic without mounting it.
 *
 * The component owns a bpmn-js NavigatedViewer, a canvas and an overlay registry, none of
 * which exist meaningfully in jsdom. Its statistics merging and badge placement are pure
 * functions of props though, so calling the options object's methods against a hand-built
 * `this` keeps the unit under test to that logic.
 */
function viewerContext(overrides = {}) {
  const vm = {
    $t: (key) => key,
    selectedInstance: null,
    activityInstance: null,
    statistics: null,
    badgeOptions: {},
    overlayList: [],
    historicActivityStatistics: [],
    staticCalledProcessDefinitions: [],
    setHtmlOnDiagram: vi.fn(),
    ...overrides
  }
  for (const [name, method] of Object.entries(BpmnViewer.methods)) {
    if (!(name in vm)) vm[name] = method.bind(vm)
    else if (typeof vm[name] === 'function' && vm[name].mock) continue
  }
  // Bind the real implementations for anything the caller did not stub.
  for (const [name, method] of Object.entries(BpmnViewer.methods)) {
    if (overrides[name] === undefined) vm[name] = method.bind(vm)
  }
  return vm
}

describe('BpmnViewer - getMergedStatistics dispatch', () => {
  it('should use the instance merge when an instance is selected', () => {
    const vm = viewerContext({
      selectedInstance: { id: 'pi1' },
      getInstanceMergedStatistics: vi.fn(() => 'instance'),
      getProcessMergedStatistics: vi.fn(() => 'process'),
      getProcessMergedStatisticsFullHistory: vi.fn(() => 'full')
    })

    expect(BpmnViewer.methods.getMergedStatistics.call(vm, [], 'full')).toBe('instance')
  })

  it('should use the runtime process merge when history is not full', () => {
    const vm = viewerContext({
      getInstanceMergedStatistics: vi.fn(() => 'instance'),
      getProcessMergedStatistics: vi.fn(() => 'process'),
      getProcessMergedStatisticsFullHistory: vi.fn(() => 'full')
    })

    expect(BpmnViewer.methods.getMergedStatistics.call(vm, [], 'activity')).toBe('process')
  })

  it('should use the full-history process merge otherwise', () => {
    const vm = viewerContext({
      getInstanceMergedStatistics: vi.fn(() => 'instance'),
      getProcessMergedStatistics: vi.fn(() => 'process'),
      getProcessMergedStatisticsFullHistory: vi.fn(() => 'full')
    })

    expect(BpmnViewer.methods.getMergedStatistics.call(vm, [], 'full')).toBe('full')
  })
})

describe('BpmnViewer - getInstanceMergedStatistics', () => {
  const call = (vm, history, level) => BpmnViewer.methods.getInstanceMergedStatistics.call(vm, history, level)

  it('should return the history untouched when there is no activity tree yet', () => {
    const history = [{ id: 'task_1', instances: 3 }]

    expect(call(viewerContext(), history, 'full')).toBe(history)
  })

  // Transition instances are activities caught between sequence flows; they only exist in
  // the runtime tree, so their count has to be layered onto the history entry.
  it('should override the history instance count from transition instances', () => {
    const vm = viewerContext({
      activityInstance: { childTransitionInstances: [{ activityId: 'task_1' }, { activityId: 'task_1' }] }
    })

    const merged = call(vm, [{ id: 'task_1', instances: 99, finished: 5 }], 'full')

    expect(merged).toEqual([{ id: 'task_1', instances: 2, finished: 5 }])
  })

  it('should leave history entries with no runtime counterpart alone', () => {
    const vm = viewerContext({ activityInstance: { childTransitionInstances: [] } })
    const stat = { id: 'task_1', instances: 3 }

    expect(call(vm, [stat], 'full')[0]).toBe(stat)
  })

  it('should append runtime-only activities that history does not know', () => {
    const vm = viewerContext({
      activityInstance: { childTransitionInstances: [{ activityId: 'task_new' }] }
    })

    const merged = call(vm, [], 'full')

    expect(merged).toEqual([{
      id: 'task_new',
      instances: 1,
      finished: 0,
      canceled: 0,
      openIncidents: 0,
      resolvedIncidents: 0,
      deletedIncidents: 0
    }])
  })

  // Below the 'full' history level the history API reports no incidents at all, so both
  // the counts and the incidents are taken from the runtime tree instead.
  it('should read incidents from the runtime tree when history is not full', () => {
    const vm = viewerContext({
      activityInstance: {
        childActivityInstances: [{ activityId: 'task_1', incidents: [{}, {}] }],
        childTransitionInstances: []
      }
    })

    const merged = call(vm, [{ id: 'task_1', instances: 0, openIncidents: 0 }], 'activity')

    expect(merged[0]).toMatchObject({ id: 'task_1', instances: 1, openIncidents: 2 })
  })

  it('should ignore child activity instances when history is full', () => {
    const vm = viewerContext({
      activityInstance: {
        childActivityInstances: [{ activityId: 'task_1', incidents: [{}] }],
        childTransitionInstances: []
      }
    })

    const stat = { id: 'task_1', instances: 7 }
    expect(call(vm, [stat], 'full')[0]).toBe(stat)
  })

  it('should sum transition and activity instances for the same activity', () => {
    const vm = viewerContext({
      activityInstance: {
        childTransitionInstances: [{ activityId: 'task_1' }],
        childActivityInstances: [{ activityId: 'task_1' }]
      }
    })

    const merged = call(vm, [], 'activity')

    expect(merged[0]).toMatchObject({ id: 'task_1', instances: 2 })
  })

  it('should default a missing incident list to zero incidents', () => {
    const vm = viewerContext({
      activityInstance: { childActivityInstances: [{ activityId: 'task_1' }], childTransitionInstances: [] }
    })

    expect(call(vm, [], 'activity')[0]).toMatchObject({ openIncidents: 0 })
  })

  it('should tolerate an activity tree with neither child collection', () => {
    const vm = viewerContext({ activityInstance: {} })

    expect(call(vm, [{ id: 'task_1', instances: 1 }], 'full')).toEqual([{ id: 'task_1', instances: 1 }])
  })
})

describe('BpmnViewer - getProcessMergedStatistics', () => {
  const call = (vm, history) => BpmnViewer.methods.getProcessMergedStatistics.call(vm, history)

  it.each([[null], [[]]])('should fall back to the history when runtime statistics are %j', (statistics) => {
    const vm = viewerContext({ statistics })
    const history = [{ id: 'task_1', instances: 2 }]

    expect(call(vm, history)).toBe(history)
  })

  it('should return an empty array when there is nothing at all', () => {
    expect(call(viewerContext({ statistics: [] }), null)).toEqual([])
  })

  // The history instance count wins when present, because it also covers activities that
  // have since finished.
  it('should prefer the history instance count over the runtime one', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1', instances: 1 }] })

    expect(call(vm, [{ id: 'task_1', instances: 9, finished: 4 }])[0]).toMatchObject({
      instances: 9, finished: 4
    })
  })

  it('should use the runtime instance count when history has none', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1', instances: 3 }] })

    expect(call(vm, [])[0]).toMatchObject({ id: 'task_1', instances: 3 })
  })

  it('should default a missing runtime instance count to zero', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1' }] })

    expect(call(vm, [])[0]).toMatchObject({ instances: 0 })
  })

  // Open incidents come only from runtime and arrive grouped by type, so they are summed.
  it('should sum runtime incident counts across incident types', () => {
    const vm = viewerContext({
      statistics: [{ id: 'task_1', instances: 1, incidents: [{ incidentCount: 2 }, { incidentCount: 3 }] }]
    })

    expect(call(vm, [])[0]).toMatchObject({ openIncidents: 5 })
  })

  it('should tolerate incident entries without a count', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1', incidents: [{}] }] })

    expect(call(vm, [])[0]).toMatchObject({ openIncidents: 0 })
  })

  it('should default the history-only counters to zero', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1' }] })

    expect(call(vm, [])[0]).toMatchObject({
      finished: 0, canceled: 0, resolvedIncidents: 0, deletedIncidents: 0
    })
  })

  it('should append history entries with no runtime counterpart', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1' }] })

    const merged = call(vm, [{ id: 'task_gone', finished: 4 }])

    expect(merged.map(s => s.id)).toEqual(['task_1', 'task_gone'])
  })

  it('should tolerate a null history', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1' }] })

    expect(call(vm, null)).toHaveLength(1)
  })
})

describe('BpmnViewer - getProcessMergedStatisticsFullHistory', () => {
  const call = (vm, history) => BpmnViewer.methods.getProcessMergedStatisticsFullHistory.call(vm, history)

  it('should keep the history instance count when it has one', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1', instances: 1 }] })

    expect(call(vm, [{ id: 'task_1', instances: 9 }])).toEqual([{ id: 'task_1', instances: 9 }])
  })

  // A finished activity has no history instance count, so the runtime figure fills in.
  it('should fill a missing history instance count from runtime', () => {
    const vm = viewerContext({ statistics: [{ id: 'task_1', instances: 4 }] })

    expect(call(vm, [{ id: 'task_1', instances: null }])).toEqual([{ id: 'task_1', instances: 4 }])
  })

  it('should pass through history entries with no runtime counterpart', () => {
    const vm = viewerContext({ statistics: [] })
    const stat = { id: 'task_1', instances: 2 }

    expect(call(vm, [stat])[0]).toBe(stat)
  })

  it('should tolerate absent runtime statistics', () => {
    const vm = viewerContext({ statistics: null })
    const stat = { id: 'task_1' }

    expect(call(vm, [stat])[0]).toBe(stat)
  })
})

// Statistics captured from a local engine with an asyncBefore task whose job failed
// in 3 instances ("Fail") and a user task waiting in 2 ("Wait"). Tokens waiting in an async job
// have no open history activity instance, so history reports 0 running instances for "Fail".
describe('BpmnViewer - useRuntimeStats', () => {
  const runtimeStatistics = [
    { id: 'Fail', instances: 3, failedJobs: 3, incidents: [{ incidentType: 'failedJob', incidentCount: 3 }] },
    { id: 'Wait', instances: 2, failedJobs: 0, incidents: [] }
  ]
  const historyStatistics = [
    { id: 'Fail', instances: 0, canceled: 0, finished: 0, openIncidents: 3, resolvedIncidents: 0, deletedIncidents: 0 },
    { id: 'Gw', instances: 0, canceled: 0, finished: 5, openIncidents: 0, resolvedIncidents: 0, deletedIncidents: 0 },
    { id: 'Start', instances: 0, canceled: 0, finished: 5, openIncidents: 0, resolvedIncidents: 0, deletedIncidents: 0 },
    { id: 'Wait', instances: 2, canceled: 0, finished: 0, openIncidents: 0, resolvedIncidents: 0, deletedIncidents: 0 }
  ]
  const byId = (merged, id) => merged.find(s => s.id === id)

  const audit = (vm) => BpmnViewer.methods.getProcessMergedStatistics.call(vm, historyStatistics)
  const full = (vm, history = historyStatistics) =>
    BpmnViewer.methods.getProcessMergedStatisticsFullHistory.call(vm, history)

  it('shows the running tokens of a failed async job with history level audit', () => {
    const vm = viewerContext({ statistics: runtimeStatistics, useRuntimeStats: true })

    const merged = audit(vm)

    expect(byId(merged, 'Fail')).toMatchObject({ instances: 3, openIncidents: 3 })
    expect(byId(merged, 'Wait')).toMatchObject({ instances: 2 })
    expect(byId(merged, 'Start')).toMatchObject({ instances: 0, finished: 5 })
  })

  it('shows the running tokens and open incidents of a failed async job with history level full', () => {
    const vm = viewerContext({ statistics: runtimeStatistics, useRuntimeStats: true })

    const merged = full(vm)

    expect(byId(merged, 'Fail')).toMatchObject({ instances: 3, openIncidents: 3 })
    expect(byId(merged, 'Wait')).toMatchObject({ instances: 2 })
    expect(byId(merged, 'Gw')).toMatchObject({ instances: 0, finished: 5 })
  })

  it('takes open incidents from runtime even when history already counts other ones', () => {
    const vm = viewerContext({ statistics: runtimeStatistics, useRuntimeStats: true })
    const history = [{ ...historyStatistics[0], openIncidents: 7, resolvedIncidents: 2 }]

    expect(byId(full(vm, history), 'Fail')).toMatchObject({ openIncidents: 3, resolvedIncidents: 2 })
  })

  it('appends activities that only runtime knows with history level full', () => {
    const vm = viewerContext({ statistics: runtimeStatistics, useRuntimeStats: true })

    expect(full(vm, [])).toEqual([
      { id: 'Fail', instances: 3, finished: 0, canceled: 0, openIncidents: 3, resolvedIncidents: 0, deletedIncidents: 0 },
      { id: 'Wait', instances: 2, finished: 0, canceled: 0, openIncidents: 0, resolvedIncidents: 0, deletedIncidents: 0 }
    ])
  })

  it('defaults missing runtime counts to zero with history level full', () => {
    const vm = viewerContext({ statistics: [{ id: 'Fail' }, { id: 'New' }], useRuntimeStats: true })

    const merged = full(vm, [{ id: 'Fail', instances: 4 }])

    expect(byId(merged, 'Fail')).toMatchObject({ instances: 0, openIncidents: 0 })
    expect(byId(merged, 'New')).toMatchObject({ instances: 0, openIncidents: 0 })
  })

  it('keeps history entries unchanged when runtime statistics are absent', () => {
    const vm = viewerContext({ statistics: null, useRuntimeStats: true })

    expect(full(vm)).toEqual(historyStatistics)
  })

  // A filtered instance list keeps the filtered history values, since runtime statistics are unfiltered
  it('keeps the history instance counts when not preferring runtime', () => {
    const vm = viewerContext({ statistics: runtimeStatistics })

    expect(byId(audit(vm), 'Fail')).toMatchObject({ instances: 0 })
    expect(byId(full(vm), 'Fail')).toMatchObject({ instances: 0 })
  })

  it.each(['useRuntimeStats', 'runtimeActivityId'])('redraws the diagram when %s changes and a viewer exists', (prop) => {
    const vm = { viewer: {}, drawDiagramState: vi.fn() }

    BpmnViewer.watch[prop].call(vm)
    BpmnViewer.watch[prop].call({ ...vm, viewer: null })

    expect(vm.drawDiagramState).toHaveBeenCalledTimes(1)
  })

  // Filtering by the activity lists every instance with a token in it, so only that activity reads runtime
  describe('runtimeActivityId', () => {
    const selected = () => viewerContext({ statistics: runtimeStatistics, runtimeActivityId: 'Fail' })

    it('takes the selected activity tokens from runtime with history level audit', () => {
      const merged = audit(selected())

      expect(byId(merged, 'Fail')).toMatchObject({ instances: 3, openIncidents: 3 })
      expect(byId(merged, 'Wait')).toMatchObject({ instances: 2 })
    })

    it('takes only the selected activity tokens from runtime with history level full', () => {
      const vm = selected()
      const history = historyStatistics.map(hs => hs.id === 'Wait' ? { ...hs, instances: 1 } : hs)

      const merged = full(vm, history)

      expect(byId(merged, 'Fail')).toMatchObject({ instances: 3, openIncidents: 3 })
      expect(byId(merged, 'Wait')).toMatchObject({ instances: 1 })
    })

    // The failed job that keeps the token waiting is an open incident, and runtime is unfiltered here
    it('appends the selected activity with its runtime incidents when history has no entry for it with history level full', () => {
      const merged = full(selected(), historyStatistics.filter(hs => hs.id !== 'Fail'))

      expect(byId(merged, 'Fail')).toEqual({
        id: 'Fail', instances: 3, finished: 0, canceled: 0, openIncidents: 3, resolvedIncidents: 0, deletedIncidents: 0
      })
    })

    it('appends the selected activity without open incidents when runtime reports none', () => {
      const vm = viewerContext({ statistics: runtimeStatistics, runtimeActivityId: 'Wait' })

      const merged = full(vm, historyStatistics.filter(hs => hs.id !== 'Wait'))

      expect(byId(merged, 'Wait')).toMatchObject({ instances: 2, openIncidents: 0 })
    })

    it('appends nothing when runtime does not know the selected activity', () => {
      const vm = viewerContext({ statistics: runtimeStatistics, runtimeActivityId: 'Gone' })

      expect(full(vm)).toHaveLength(historyStatistics.length)
    })
  })
})

describe('BpmnViewer - badge placement', () => {
  const stat = (overrides = {}) => ({
    id: 'task_1', instances: 0, finished: 0, canceled: 0,
    openIncidents: 0, resolvedIncidents: 0, deletedIncidents: 0, ...overrides
  })

  const placements = (vm) => vm.setHtmlOnDiagram.mock.calls.map(([, , position]) => position)

  describe('drawActivityBadges', () => {
    it('should draw nothing for an activity absent from the diagram', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })
      const elementRegistry = { get: vi.fn(() => null) }

      BpmnViewer.methods.drawActivityBadges.call(vm, stat({ instances: 5 }), elementRegistry)

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })

    it('should draw every enabled badge type for an activity on the diagram', () => {
      const vm = viewerContext({
        setHtmlOnDiagram: vi.fn(),
        selectedInstance: { id: 'pi1' },
        badgeOptions: {
          showCanceled: true, showHistory: true, showClosedIncidents: true,
          showRunning: true, showIncidents: true
        }
      })
      const elementRegistry = { get: vi.fn(() => ({ id: 'task_1' })) }

      BpmnViewer.methods.drawActivityBadges.call(
        vm,
        stat({ canceled: 1, finished: 3, resolvedIncidents: 1, instances: 2, openIncidents: 4 }),
        elementRegistry
      )

      expect(vm.setHtmlOnDiagram).toHaveBeenCalledTimes(5)
    })

    it('should fall back to no badge options at all', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn(), badgeOptions: null })
      const elementRegistry = { get: vi.fn(() => ({ id: 'task_1' })) }

      BpmnViewer.methods.drawActivityBadges.call(vm, stat({ instances: 5 }), elementRegistry)

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })
  })

  describe('drawCanceledBadge', () => {
    it('should place a canceled badge bottom-right', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawCanceledBadge.call(vm, stat({ canceled: 2 }), { showCanceled: true })

      expect(vm.setHtmlOnDiagram).toHaveBeenCalledWith('task_1', expect.stringContaining('bg-warning'), { bottom: 15, right: 13 })
    })

    it.each([
      ['the option is off', stat({ canceled: 2 }), {}],
      ['there are none', stat({ canceled: 0 }), { showCanceled: true }]
    ])('should draw nothing when %s', (_label, s, options) => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawCanceledBadge.call(vm, s, options)

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })
  })

  describe('drawFinishedBadge', () => {
    // Canceled instances are also counted as finished, so they are subtracted to avoid
    // showing them twice.
    it('should exclude canceled instances from the finished count', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawFinishedBadge.call(vm, stat({ finished: 5, canceled: 2 }), { showHistory: true })

      expect(vm.setHtmlOnDiagram).toHaveBeenCalledWith('task_1', expect.stringContaining('>3<'), expect.any(Object))
    })

    it('should stack above the canceled badge when one is present', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawFinishedBadge.call(vm, stat({ finished: 5, canceled: 2 }), { showHistory: true })

      expect(placements(vm)[0]).toEqual({ bottom: 35, right: 13 })
    })

    it('should sit at the bottom when there is no canceled badge', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawFinishedBadge.call(vm, stat({ finished: 5 }), { showHistory: true })

      expect(placements(vm)[0]).toEqual({ bottom: 15, right: 13 })
    })

    it('should draw nothing when every finished instance was canceled', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawFinishedBadge.call(vm, stat({ finished: 2, canceled: 2 }), { showHistory: true })

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })

    it('should draw nothing when history badges are off', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawFinishedBadge.call(vm, stat({ finished: 5 }), {})

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })
  })

  describe('drawRunningInstancesBadge', () => {
    it('should place the running badge bottom-left', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawRunningInstancesBadge.call(vm, stat({ instances: 3 }), { showRunning: true })

      expect(vm.setHtmlOnDiagram).toHaveBeenCalledWith('task_1', expect.stringContaining('bg-info'), { bottom: 15, left: -7 })
    })

    it.each([
      ['the option is off', stat({ instances: 3 }), {}],
      ['there are none', stat({ instances: 0 }), { showRunning: true }]
    ])('should draw nothing when %s', (_label, s, options) => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawRunningInstancesBadge.call(vm, s, options)

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })
  })

  describe('drawOpenIncidentsBadge', () => {
    // The incident badge shifts right so it does not cover the running-instances badge.
    it('should shift right of the running badge when instances are shown', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawOpenIncidentsBadge.call(vm, stat({ instances: 2, openIncidents: 1 }), { showIncidents: true })

      expect(placements(vm)[0]).toEqual({ bottom: 15, left: 18 })
    })

    it('should take the bottom-left slot when there are no running instances', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawOpenIncidentsBadge.call(vm, stat({ openIncidents: 1 }), { showIncidents: true })

      expect(placements(vm)[0]).toEqual({ bottom: 15, left: -7 })
    })

    it.each([
      ['the option is off', stat({ openIncidents: 1 }), {}],
      ['there are none', stat({ openIncidents: 0 }), { showIncidents: true }]
    ])('should draw nothing when %s', (_label, s, options) => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawOpenIncidentsBadge.call(vm, s, options)

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })
  })

  describe('drawClosedIncidentsBadge', () => {
    const inInstanceView = () => viewerContext({ setHtmlOnDiagram: vi.fn(), selectedInstance: { id: 'pi1' } })

    it('should render a "!" marker for resolved incidents', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(vm, stat({ resolvedIncidents: 1 }), { showClosedIncidents: true })

      expect(vm.setHtmlOnDiagram).toHaveBeenCalledWith('task_1', expect.stringContaining('>!<'), expect.any(Object))
    })

    it('should render for deleted incidents too', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(vm, stat({ deletedIncidents: 2 }), { showClosedIncidents: true })

      expect(vm.setHtmlOnDiagram).toHaveBeenCalled()
    })

    // Closed incidents are only meaningful for one concrete instance.
    it('should draw nothing outside the instance view', () => {
      const vm = viewerContext({ setHtmlOnDiagram: vi.fn() })

      BpmnViewer.methods.drawClosedIncidentsBadge.call(vm, stat({ resolvedIncidents: 1 }), { showClosedIncidents: true })

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })

    it('should draw nothing when the option is off', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(vm, stat({ resolvedIncidents: 1 }), {})

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })

    it('should draw nothing when no incident was ever closed', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(vm, stat(), { showClosedIncidents: true })

      expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    })

    it('should shift left of an occupying canceled badge', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(
        vm, stat({ resolvedIncidents: 1, canceled: 2 }), { showClosedIncidents: true, showCanceled: true }
      )

      expect(placements(vm)[0]).toEqual({ bottom: 15, right: 36 })
    })

    it('should shift left of an occupying finished badge', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(
        vm, stat({ resolvedIncidents: 1, finished: 3 }), { showClosedIncidents: true, showHistory: true }
      )

      expect(placements(vm)[0]).toEqual({ bottom: 15, right: 36 })
    })

    it('should take the bottom-right slot when nothing else occupies it', () => {
      const vm = inInstanceView()

      BpmnViewer.methods.drawClosedIncidentsBadge.call(
        vm, stat({ resolvedIncidents: 1 }), { showClosedIncidents: true }
      )

      expect(placements(vm)[0]).toEqual({ bottom: 15, right: 13 })
    })
  })
})

describe('BpmnViewer - getTypeAllowed', () => {
  it('should accept a type matching one of the allowed fragments', () => {
    expect(BpmnViewer.methods.getTypeAllowed('bpmn:UserTask', ['UserTask', 'ServiceTask'])).toBe(true)
  })

  it('should reject a type matching none of them', () => {
    expect(BpmnViewer.methods.getTypeAllowed('bpmn:Gateway', ['UserTask'])).toBe(false)
  })

  it('should reject when no types are allowed', () => {
    expect(BpmnViewer.methods.getTypeAllowed('bpmn:UserTask', [])).toBe(false)
  })

  // The check is a substring match, which is what lets 'Task' cover every task flavour.
  it('should match on a substring', () => {
    expect(BpmnViewer.methods.getTypeAllowed('bpmn:ServiceTask', ['Task'])).toBe(true)
  })
})

describe('BpmnViewer - overlay bookkeeping', () => {
  it('setHtmlOnDiagram should register the overlay and remember its id', () => {
    const add = vi.fn(() => 'overlay-1')
    const vm = { viewer: { get: () => ({ add }) }, overlayList: [] }

    const id = BpmnViewer.methods.setHtmlOnDiagram.call(vm, 'task_1', '<b>x</b>', { bottom: 1 })

    expect(add).toHaveBeenCalledWith('task_1', { position: { bottom: 1 }, html: '<b>x</b>' })
    expect(id).toBe('overlay-1')
    expect(vm.overlayList).toEqual(['overlay-1'])
  })

  // Overlays outlive a diagram redraw unless they are explicitly removed, so the tracked
  // list must be both drained and emptied.
  it('cleanDiagramState should remove every tracked overlay and clear the list', () => {
    const remove = vi.fn()
    const overlayList = ['a', 'b']
    const vm = { viewer: { get: () => ({ remove }) }, overlayList }

    BpmnViewer.methods.cleanDiagramState.call(vm)

    expect(remove).toHaveBeenCalledWith('a')
    expect(remove).toHaveBeenCalledWith('b')
    expect(overlayList).toEqual([])
  })

  it('cleanDiagramState should accept an explicit list', () => {
    const remove = vi.fn()
    const vm = { viewer: { get: () => ({ remove }) }, overlayList: ['tracked'] }
    const explicit = ['x']

    BpmnViewer.methods.cleanDiagramState.call(vm, explicit)

    expect(remove).toHaveBeenCalledWith('x')
    expect(remove).not.toHaveBeenCalledWith('tracked')
    expect(explicit).toEqual([])
    expect(vm.overlayList).toEqual(['tracked'])
  })
})

/**
 * A stubbed bpmn-js viewer. `get(name)` is how the component reaches every service it
 * uses, so one lookup table stands in for canvas, elementRegistry, overlays and zoomScroll.
 */
function viewerStub({ elements = [], graphics = () => null, overlays = {} } = {}) {
  const byId = new Map(elements.map(el => [el.id, el]))
  const services = {
    canvas: { zoom: vi.fn(), viewbox: vi.fn(), scrollToElement: vi.fn() },
    zoomScroll: { stepZoom: vi.fn(), reset: vi.fn() },
    elementRegistry: {
      get: vi.fn(id => byId.get(id) || null),
      getAll: vi.fn(() => elements),
      getGraphics: vi.fn(graphics)
    },
    overlays: { add: vi.fn(() => 'overlay-1'), remove: vi.fn(), ...overlays }
  }
  return { get: vi.fn(name => services[name]), services }
}

describe('BpmnViewer - zoom controls', () => {
  it('should step the zoom in', () => {
    const viewer = viewerStub()
    BpmnViewer.methods.zoomIn.call({ viewer })
    expect(viewer.services.zoomScroll.stepZoom).toHaveBeenCalledWith(1)
  })

  it('should step the zoom out', () => {
    const viewer = viewerStub()
    BpmnViewer.methods.zoomOut.call({ viewer })
    expect(viewer.services.zoomScroll.stepZoom).toHaveBeenCalledWith(-1)
  })

  it('should reset the zoom', () => {
    const viewer = viewerStub()
    BpmnViewer.methods.resetZoom.call({ viewer })
    expect(viewer.services.zoomScroll.reset).toHaveBeenCalled()
  })

  it('setViewbox should apply the viewbox to the canvas', () => {
    const viewer = viewerStub()
    const viewbox = { x: 1, y: 2, width: 3, height: 4 }

    BpmnViewer.methods.setViewbox.call({ viewer }, viewbox)

    expect(viewer.services.canvas.viewbox).toHaveBeenCalledWith(viewbox)
  })

  // The viewer is torn down on unmount while a restore may still be pending.
  it('setViewbox should do nothing without a viewer', () => {
    expect(() => BpmnViewer.methods.setViewbox.call({ viewer: null }, {})).not.toThrow()
  })
})

describe('BpmnViewer - highlightElement', () => {
  const shape = () => {
    const classList = { add: vi.fn(), remove: vi.fn(), contains: vi.fn(() => false) }
    return { classList }
  }
  const gfxFor = (target) => ({ querySelector: vi.fn(() => target) })

  it('should highlight the element named by a plain id', () => {
    const target = shape()
    const viewer = viewerStub({ elements: [{ id: 'task_1' }], graphics: () => gfxFor(target) })
    const vm = { viewer, currentHighlight: null }

    BpmnViewer.methods.highlightElement.call(vm, 'task_1')

    expect(target.classList.add).toHaveBeenCalledWith('bpmn-highlight')
    expect(vm.currentHighlight).toEqual({ id: 'task_1', shape: target })
    expect(viewer.services.canvas.scrollToElement).toHaveBeenCalledWith('task_1')
  })

  it('should accept an object carrying an activityId', () => {
    const target = shape()
    const viewer = viewerStub({ elements: [{ id: 'task_1' }], graphics: () => gfxFor(target) })
    const vm = { viewer, currentHighlight: null }

    BpmnViewer.methods.highlightElement.call(vm, { activityId: 'task_1' })

    expect(target.classList.add).toHaveBeenCalled()
  })

  it.each([[null], [undefined], [{}], [42]])('should ignore the selection %j', (item) => {
    const viewer = viewerStub()
    expect(() => BpmnViewer.methods.highlightElement.call({ viewer }, item)).not.toThrow()
    expect(viewer.get).not.toHaveBeenCalled()
  })

  // Selecting nothing clears the previous highlight rather than leaving it stuck on.
  it('should clear the previous highlight for an empty id', () => {
    const previous = shape()
    const vm = { viewer: viewerStub(), currentHighlight: { id: 'old', shape: previous } }

    BpmnViewer.methods.highlightElement.call(vm, '')

    expect(previous.classList.remove).toHaveBeenCalledWith('bpmn-highlight')
    expect(vm.currentHighlight).toBeNull()
  })

  it('should tolerate an empty id with nothing highlighted', () => {
    const vm = { viewer: viewerStub(), currentHighlight: null }

    expect(() => BpmnViewer.methods.highlightElement.call(vm, '')).not.toThrow()
  })

  it('should move the highlight off the previously selected element', () => {
    const previous = shape()
    const target = shape()
    const viewer = viewerStub({ elements: [{ id: 'task_2' }], graphics: () => gfxFor(target) })
    const vm = { viewer, currentHighlight: { id: 'task_1', shape: previous } }

    BpmnViewer.methods.highlightElement.call(vm, 'task_2')

    expect(previous.classList.remove).toHaveBeenCalledWith('bpmn-highlight')
    expect(target.classList.add).toHaveBeenCalled()
  })

  it('should keep the highlight when the same element is selected again', () => {
    const target = shape()
    const viewer = viewerStub({ elements: [{ id: 'task_1' }], graphics: () => gfxFor(target) })
    const vm = { viewer, currentHighlight: { id: 'task_1', shape: target } }

    BpmnViewer.methods.highlightElement.call(vm, 'task_1')

    expect(target.classList.remove).not.toHaveBeenCalled()
  })

  it('should do nothing when the element is not on the diagram', () => {
    const viewer = viewerStub({ elements: [] })
    const vm = { viewer, currentHighlight: null }

    BpmnViewer.methods.highlightElement.call(vm, 'missing')

    expect(vm.currentHighlight).toBeNull()
  })

  it('should do nothing when the element has no graphics yet', () => {
    const viewer = viewerStub({ elements: [{ id: 'task_1' }], graphics: () => null })
    const vm = { viewer, currentHighlight: null }

    BpmnViewer.methods.highlightElement.call(vm, 'task_1')

    expect(vm.currentHighlight).toBeNull()
  })

  // Some shapes (e.g. groups) have no rect/path child, so the group node is highlighted.
  it('should fall back to the graphics node when it has no rect or path', () => {
    const gfx = { querySelector: vi.fn(() => null), classList: { add: vi.fn(), remove: vi.fn() } }
    const viewer = viewerStub({ elements: [{ id: 'task_1' }], graphics: () => gfx })
    const vm = { viewer, currentHighlight: null }

    BpmnViewer.methods.highlightElement.call(vm, 'task_1')

    expect(gfx.classList.add).toHaveBeenCalledWith('bpmn-highlight')
  })
})

describe('BpmnViewer - buildActivityMap', () => {
  it('should publish an id-to-name map of the named elements', () => {
    const commit = vi.fn()
    const elementRegistry = {
      getAll: () => [
        { businessObject: { id: 'task_1', name: 'Approve' } },
        { businessObject: { id: 'task_2', name: 'Reject' } }
      ]
    }

    BpmnViewer.methods.buildActivityMap.call({ $store: { commit } }, elementRegistry)

    expect(commit).toHaveBeenCalledWith('setProcessActivities', { task_1: 'Approve', task_2: 'Reject' })
  })

  // Sequence flows and unlabelled shapes have no name and would pollute the map.
  it('should skip elements without an id or a name', () => {
    const commit = vi.fn()
    const elementRegistry = {
      getAll: () => [
        { businessObject: { id: 'task_1', name: 'Approve' } },
        { businessObject: { id: 'flow_1' } },
        { businessObject: { name: 'nameless' } },
        {}
      ]
    }

    BpmnViewer.methods.buildActivityMap.call({ $store: { commit } }, elementRegistry)

    expect(commit).toHaveBeenCalledWith('setProcessActivities', { task_1: 'Approve' })
  })

  // The incident list filters external task incidents differently: the engine decides it the same
  // way (camunda:type="external", case-insensitive).
  it('should publish the ids of the external tasks, named or not', () => {
    const commit = vi.fn()
    // a business object reads its attributes through get(), as in bpmn-js
    const shape = (properties) => ({ businessObject: { ...properties, get: (key) => ({ 'camunda:type': properties.type })[key] } })
    const elementRegistry = {
      getAll: () => [
        shape({ id: 'external_1', name: 'Charge', type: 'external' }),
        shape({ id: 'external_2', type: 'External' }),
        shape({ id: 'mail_1', name: 'Mail', type: 'mail' }),
        shape({ id: 'task_1', name: 'Approve' }),
        { businessObject: { id: 'task_2', name: 'Reject' } },
        shape({ type: 'external' })
      ]
    }

    BpmnViewer.methods.buildActivityMap.call({ $store: { commit } }, elementRegistry)

    expect(commit).toHaveBeenCalledWith('setExternalTaskActivityIds', ['external_1', 'external_2'])
  })

  it('should publish no external tasks when the diagram has none', () => {
    const commit = vi.fn()

    BpmnViewer.methods.buildActivityMap.call({ $store: { commit } }, { getAll: () => [] })

    expect(commit).toHaveBeenCalledWith('setExternalTaskActivityIds', [])
  })
})

describe('BpmnViewer - setSelectableOnAllowedElements', () => {
  const gfxStub = (contains = false) => ({
    classList: { add: vi.fn(), contains: vi.fn(() => contains) }
  })

  it('should mark an interactive element as selectable', () => {
    const gfx = gfxStub()
    const viewer = viewerStub({ elements: [{ id: 'task_1', type: 'bpmn:UserTask' }], graphics: () => gfx })

    BpmnViewer.methods.setSelectableOnAllowedElements.call({
      viewer, getTypeAllowed: () => true
    })

    expect(gfx.classList.add).toHaveBeenCalledWith('selectable')
  })

  it('should leave non-interactive element types alone', () => {
    const gfx = gfxStub()
    const viewer = viewerStub({ elements: [{ id: 'flow_1', type: 'bpmn:SequenceFlow' }], graphics: () => gfx })

    BpmnViewer.methods.setSelectableOnAllowedElements.call({
      viewer, getTypeAllowed: () => false
    })

    expect(gfx.classList.add).not.toHaveBeenCalled()
  })

  it('should not add the class twice', () => {
    const gfx = gfxStub(true)
    const viewer = viewerStub({ elements: [{ id: 'task_1', type: 'bpmn:UserTask' }], graphics: () => gfx })

    BpmnViewer.methods.setSelectableOnAllowedElements.call({
      viewer, getTypeAllowed: () => true
    })

    expect(gfx.classList.add).not.toHaveBeenCalled()
  })

  it('should tolerate an element with no graphics', () => {
    const viewer = viewerStub({ elements: [{ id: 'task_1', type: 'bpmn:UserTask' }], graphics: () => null })

    expect(() => BpmnViewer.methods.setSelectableOnAllowedElements.call({
      viewer, getTypeAllowed: () => true
    })).not.toThrow()
  })

  // The real allow-list lives in the module, so this pins which types actually respond to
  // a click on the diagram.
  it('should use the component\'s own type allow-list', () => {
    const marked = []
    const elements = [
      { id: 'a', type: 'bpmn:UserTask' },
      { id: 'b', type: 'bpmn:SequenceFlow' },
      { id: 'c', type: 'bpmn:CallActivity' }
    ]
    const viewer = viewerStub({
      elements,
      graphics: (el) => ({ classList: { add: () => marked.push(el.id), contains: () => false } })
    })
    const vm = { viewer }
    vm.getTypeAllowed = BpmnViewer.methods.getTypeAllowed.bind(vm)

    BpmnViewer.methods.setSelectableOnAllowedElements.call(vm)

    expect(marked).toContain('a')
    expect(marked).toContain('c')
    expect(marked).not.toContain('b')
  })
})

describe('BpmnViewer - drawActivitiesBadges', () => {
  it('should draw badges for every merged statistic', () => {
    const drawActivityBadges = vi.fn()
    const elementRegistry = {}
    const vm = {
      historicActivityStatistics: [{ id: 'task_1' }],
      $root: { config: { camundaHistoryLevel: 'full' } },
      getMergedStatistics: vi.fn(() => [{ id: 'task_1' }, { id: 'task_2' }]),
      drawActivityBadges
    }

    BpmnViewer.methods.drawActivitiesBadges.call(vm, elementRegistry)

    expect(vm.getMergedStatistics).toHaveBeenCalledWith([{ id: 'task_1' }], 'full')
    expect(drawActivityBadges).toHaveBeenCalledTimes(2)
    expect(drawActivityBadges).toHaveBeenCalledWith({ id: 'task_1' }, elementRegistry)
  })
})

describe('BpmnViewer - drawJobDefinitionBadges', () => {
  const vmWith = (overrides = {}) => ({
    $t: (key) => key,
    badgeOptions: {},
    suspendedOverlayMap: {},
    jobDefinitions: [],
    viewer: viewerStub({ elements: [{ id: 'task_1' }] }),
    ...overrides
  })

  it('should mark a suspended job definition with a pause badge', () => {
    const vm = vmWith({ jobDefinitions: [{ activityId: 'task_1', suspended: true }] })

    BpmnViewer.methods.drawJobDefinitionBadges.call(vm)

    expect(vm.viewer.services.overlays.add).toHaveBeenCalledWith('task_1', {
      position: { top: -10, right: 15 },
      html: expect.stringContaining('mdi-pause')
    })
    expect(vm.suspendedOverlayMap).toEqual({ task_1: 'overlay-1' })
  })

  it('should not badge an active job definition', () => {
    const vm = vmWith({ jobDefinitions: [{ activityId: 'task_1', suspended: false }] })

    BpmnViewer.methods.drawJobDefinitionBadges.call(vm)

    expect(vm.viewer.services.overlays.add).not.toHaveBeenCalled()
  })

  it('should not badge a job definition whose activity is off-diagram', () => {
    const vm = vmWith({ jobDefinitions: [{ activityId: 'missing', suspended: true }] })

    BpmnViewer.methods.drawJobDefinitionBadges.call(vm)

    expect(vm.viewer.services.overlays.add).not.toHaveBeenCalled()
  })

  // Redrawing must clear the previous pause badges, or they accumulate on every refresh.
  it('should remove the badges from the previous draw', () => {
    const vm = vmWith({
      suspendedOverlayMap: { task_1: 'stale-1', task_2: 'stale-2' },
      jobDefinitions: []
    })

    BpmnViewer.methods.drawJobDefinitionBadges.call(vm)

    expect(vm.viewer.services.overlays.remove).toHaveBeenCalledWith('stale-1')
    expect(vm.viewer.services.overlays.remove).toHaveBeenCalledWith('stale-2')
    expect(vm.suspendedOverlayMap).toEqual({})
  })

  it('should do nothing when job definition badges are switched off', () => {
    const vm = vmWith({
      badgeOptions: { showJobDefinitions: false },
      suspendedOverlayMap: { task_1: 'stale' },
      jobDefinitions: [{ activityId: 'task_1', suspended: true }]
    })

    BpmnViewer.methods.drawJobDefinitionBadges.call(vm)

    expect(vm.viewer.services.overlays.remove).not.toHaveBeenCalled()
  })

  it('should do nothing before the viewer exists', () => {
    const vm = vmWith({ viewer: null })

    expect(() => BpmnViewer.methods.drawJobDefinitionBadges.call(vm)).not.toThrow()
  })

  it.each([[null], [undefined], ['not-an-array']])('should do nothing for jobDefinitions %j', (jobDefinitions) => {
    const vm = vmWith({ jobDefinitions, suspendedOverlayMap: { task_1: 'stale' } })

    BpmnViewer.methods.drawJobDefinitionBadges.call(vm)

    expect(vm.viewer.services.overlays.remove).not.toHaveBeenCalled()
  })
})

describe('BpmnViewer - drawDiagramState', () => {
  const vmWith = (overrides = {}) => ({
    viewer: viewerStub(),
    cleanDiagramState: vi.fn(),
    drawActivitiesBadges: vi.fn(),
    drawSubprocessLinks: vi.fn(),
    drawJobDefinitionBadges: vi.fn(),
    setSelectableOnAllowedElements: vi.fn(),
    buildActivityMap: vi.fn(),
    jobDefinitions: null,
    ...overrides
  })

  it('should clear the old overlays before drawing the new ones', () => {
    const order = []
    const vm = vmWith({
      cleanDiagramState: vi.fn(() => order.push('clean')),
      drawActivitiesBadges: vi.fn(() => order.push('badges'))
    })

    BpmnViewer.methods.drawDiagramState.call(vm)

    expect(order).toEqual(['clean', 'badges'])
  })

  it('should draw activity badges, subprocess links, selectability and the activity map', () => {
    const vm = vmWith()

    BpmnViewer.methods.drawDiagramState.call(vm)

    expect(vm.drawActivitiesBadges).toHaveBeenCalled()
    expect(vm.drawSubprocessLinks).toHaveBeenCalled()
    expect(vm.setSelectableOnAllowedElements).toHaveBeenCalled()
    expect(vm.buildActivityMap).toHaveBeenCalled()
  })

  it('should draw job definition badges only when job definitions are loaded', () => {
    const withJobs = vmWith({ jobDefinitions: [] })
    BpmnViewer.methods.drawDiagramState.call(withJobs)
    expect(withJobs.drawJobDefinitionBadges).toHaveBeenCalled()

    const withoutJobs = vmWith({ jobDefinitions: null })
    BpmnViewer.methods.drawDiagramState.call(withoutJobs)
    expect(withoutJobs.drawJobDefinitionBadges).not.toHaveBeenCalled()
  })
})

describe('BpmnViewer - navigateToSubprocess', () => {
  it('should route to the called instance when one is known', async () => {
    const push = vi.fn()
    const vm = { $router: { push }, processDefinitionId: 'pd-parent' }

    await BpmnViewer.methods.navigateToSubprocess.call(vm, 'sub', 2, 'pi-child')

    expect(push).toHaveBeenCalledWith({
      name: 'process-instance-id',
      params: { instanceId: 'pi-child' },
      query: { parentProcessDefinitionId: 'pd-parent', tab: 'variables' }
    })
  })

  // Without a concrete instance the definition's instance list is the useful destination.
  it('should route to the called definition when no instance is known', async () => {
    const push = vi.fn()
    const vm = { $router: { push }, processDefinitionId: 'pd-parent' }

    await BpmnViewer.methods.navigateToSubprocess.call(vm, 'sub', 2, null)

    expect(push).toHaveBeenCalledWith({
      name: 'process',
      params: { processKey: 'sub', versionIndex: 2 },
      query: { parentProcessDefinitionId: 'pd-parent', tab: 'instances' }
    })
  })
})

describe('BpmnViewer - drawSubprocessLinks', () => {
  // Without the camunda moddle extension, get() reads camunda: attributes from $attrs
  const callActivity = (id, calledElement, $attrs = {}) => ({
    id, type: 'bpmn:CallActivity', businessObject: { calledElement, $attrs, get: (name) => $attrs[name] }
  })

  const vmWith = (overrides = {}) => ({
    $t: (key) => key,
    badgeOptions: {},
    processDefinitionId: 'pd-parent',
    selectedInstance: null,
    historicActivityStatistics: [],
    staticCalledProcessDefinitions: [],
    setHtmlOnDiagram: vi.fn(),
    openSubprocess: vi.fn(),
    hasExpressionReference: BpmnViewer.methods.hasExpressionReference,
    getSubprocessLinkTitleKey: BpmnViewer.methods.getSubprocessLinkTitleKey,
    get selectedInstanceActivityHistory() {
      return BpmnViewer.computed.selectedInstanceActivityHistory.call(this)
    },
    ...overrides
  })

  const buttonFrom = (vm) => vm.setHtmlOnDiagram.mock.calls[0][1].querySelector('button')
  const titleFrom = (vm) => vm.setHtmlOnDiagram.mock.calls[0][1].title
  const registryWith = (element) => ({ getAll: () => [element], get: () => element })

  // The engine leaves such a call activity out of its static list, so the target is only known at runtime
  it.each([
    'camunda:calledElementVersion',
    'camunda:calledElementVersionTag',
    'camunda:calledElementTenantId'
  ])('should treat a fixed name with an expression in %s as dynamic', (attribute) => {
    const vm = vmWith()

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub', { [attribute]: '${v}' })))

    expect(buttonFrom(vm).disabled).toBe(true)
    expect(titleFrom(vm)).toBe('bpmn-viewer.legend.disabledSubprocess')
  })

  it('should ignore expressions in attributes that do not pick the called definition', () => {
    const vm = vmWith()

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub', { 'camunda:asyncBefore': '${x}' })))

    expect(titleFrom(vm)).toBe('bpmn-viewer.legend.notFoundSubprocess')
  })

  // Trust the engine: a definition it resolved is static even if some attribute holds an expression
  it('should keep a resolved definition static despite an expression attribute', () => {
    const vm = vmWith({
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub', { 'camunda:calledElementVersion': '${v}' })))

    expect(buttonFrom(vm).disabled).toBe(false)
    buttonFrom(vm).click()
    expect(vm.openSubprocess).toHaveBeenCalledWith('call_1', expect.objectContaining({ key: 'sub' }))
  })

  // The called instance exists even when the engine could not resolve the fixed name statically
  it('should enable an unresolved fixed name in an instance once it started a called instance', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' },
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(buttonFrom(vm).disabled).toBe(false)
  })

  it('should keep an unresolved fixed name disabled outside an instance', () => {
    const vm = vmWith({ historicActivityStatistics: [{ id: 'call_1', instances: 2 }] })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(buttonFrom(vm).disabled).toBe(true)
  })

  // Cancelled before the called process started, waiting on an async job, or a case call (camunda:caseRef):
  // it ran, but there is no called process instance to open, so an enabled link would do nothing
  it('should keep a call activity that ran without starting a called instance disabled', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' },
      historicActivityStatistics: [{ id: 'call_1', canceled: 1 }],
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: null }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', '${subKey}')))

    expect(buttonFrom(vm).disabled).toBe(true)
  })

  // ProcessDefinitionView keeps passing the previous instance's history until the new one has loaded
  it('should ignore the activity history of another instance', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi2', processDefinitionId: 'pd-parent' },
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', '${subKey}')))

    expect(buttonFrom(vm).disabled).toBe(true)
  })

  // Its called instance may have started after the history was loaded: the click looks it up
  it('should enable a running expression in an instance without a called instance in its history', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' },
      historicActivityStatistics: [{ id: 'call_1', instances: 1 }],
      activityInstanceHistory: null
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', '${subKey}')))

    expect(buttonFrom(vm).disabled).toBe(false)
    buttonFrom(vm).click()
    expect(vm.openSubprocess).toHaveBeenCalledWith('call_1', undefined)
  })

  // The instance's activity history may still be loading or not exist (history level none)
  it('should keep an expression that is not running disabled in an instance without its activity history', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' },
      activityInstanceHistory: null
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', '${subKey}')))

    expect(buttonFrom(vm).disabled).toBe(true)
  })

  // Switching definitions: the new definition's links belong on its diagram, which is not imported yet
  it('should draw no links while the previous definition\'s diagram is still shown', () => {
    const vm = vmWith({
      diagramOutdated: true,
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
  })

  // Loading, failed, or a viewer without a definition: "not deployed" would be a guess
  it('should not claim "not deployed" while the static definitions are unknown', () => {
    const vm = vmWith({ staticCalledProcessDefinitions: null })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(buttonFrom(vm).disabled).toBe(true)
    expect(titleFrom(vm)).toBe('bpmn-viewer.legend.unknownSubprocess')
  })

  it('should place an enabled link button on a statically called activity', () => {
    const vm = vmWith({
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: (id) => callActivity(id, 'sub') }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram).toHaveBeenCalledWith('call_1', expect.any(HTMLElement), { bottom: -7, right: 15 })
    expect(buttonFrom(vm).disabled) .toBe(false)
  })

  it('should invoke openSubprocess when the button is clicked', () => {
    const vm = vmWith({
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: (id) => callActivity(id, 'sub') }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)
    buttonFrom(vm).click()

    expect(vm.openSubprocess).toHaveBeenCalledWith('call_1', expect.objectContaining({ key: 'sub' }))
  })

  // A dynamic calledElement is an expression, so the target is unknown until something has
  // actually run — the link stays disabled until then.
  it('should disable the link on a dynamic call activity that never ran', () => {
    const vm = vmWith()
    const registry = {
      getAll: () => [callActivity('call_1', '${subKey}')],
      get: (id) => callActivity(id, '${subKey}')
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(true)
    expect(vm.setHtmlOnDiagram.mock.calls[0][1].title).toBe('bpmn-viewer.legend.disabledSubprocess')
  })

  it('should enable a dynamic call activity that has running instances', () => {
    const vm = vmWith({ historicActivityStatistics: [{ id: 'call_1', instances: 1 }] })
    const registry = {
      getAll: () => [callActivity('call_1', '${subKey}')],
      get: (id) => callActivity(id, '${subKey}')
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(false)
  })

  it('should enable a dynamic call activity that started a called instance in this instance', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-other' },
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }]
    })
    const registry = {
      getAll: () => [callActivity('call_1', '${subKey}')],
      get: (id) => callActivity(id, '${subKey}')
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(false)
  })

  // Cancelled after it started the called process: that instance is still there to open
  it('should enable a cancelled call activity that had started a called instance', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' },
      historicActivityStatistics: [{ id: 'call_1', canceled: 1 }],
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }]
    })
    const registry = {
      getAll: () => [callActivity('call_1', '${subKey}')],
      get: (id) => callActivity(id, '${subKey}')
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(false)
  })

  // A dynamic call has no calledProcess; an instance without processDefinitionId must not
  // count as "already showing it" just because both ids are undefined.
  it('should enable an executed dynamic link when neither the call nor the instance has a definition id', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1' },
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }]
    })
    const registry = {
      getAll: () => [callActivity('call_1', '${subKey}')],
      get: (id) => callActivity(id, '${subKey}')
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(false)
  })

  // An expression anywhere in calledElement is evaluated at runtime, not only a whole ${...}
  it.each(['sub_${suffix}', '#{subKey}'])('should treat %s as dynamic', (calledElement) => {
    const vm = vmWith()
    const registry = {
      getAll: () => [callActivity('call_1', calledElement)],
      get: (id) => callActivity(id, calledElement)
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram.mock.calls[0][1].title).toBe('bpmn-viewer.legend.disabledSubprocess')
  })

  // Following the link would just reload the diagram already on screen.
  it('should disable the link when it points at the definition already shown', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'sub-1' },
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: (id) => callActivity(id, 'sub') }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(true)
    expect(vm.setHtmlOnDiagram.mock.calls[0][1].title).toBe('bpmn-viewer.legend.currentSubprocess')
  })

  // The link opens the called instance there, which is a different page than the one shown
  it('should enable a recursive call in an instance once it started a called instance', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'sub-1' },
      activityInstanceHistory: [{ processInstanceId: 'pi1', activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }],
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(buttonFrom(vm).disabled).toBe(false)
  })

  it('should disable a recursive call in the definition view', () => {
    const vm = vmWith({
      processDefinitionId: 'sub-1',
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(buttonFrom(vm).disabled).toBe(true)
    expect(titleFrom(vm)).toBe('bpmn-viewer.legend.currentSubprocess')
  })

  it('should remember the link overlays so they can be redrawn on their own', () => {
    const vm = vmWith({ setHtmlOnDiagram: vi.fn(() => 'overlay-1') })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(vm.subprocessLinkOverlays).toEqual(['overlay-1'])
  })

  // CIB7-2717: a fixed calledElement is never "resolved at runtime"; without a matching
  // deployed definition the tooltip must say so instead.
  it('should not claim runtime resolution for a fixed calledElement without a definition', () => {
    const vm = vmWith({ selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' } })
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: (id) => callActivity(id, 'sub') }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(true)
    expect(vm.setHtmlOnDiagram.mock.calls[0][1].title).toBe('bpmn-viewer.legend.notFoundSubprocess')
  })

  it('should enable a fixed calledElement in the instance view once its definition is known', () => {
    const vm = vmWith({
      selectedInstance: { id: 'pi1', processDefinitionId: 'pd-parent' },
      staticCalledProcessDefinitions: [{ id: 'sub-1', key: 'sub', calledFromActivityIds: ['call_1'] }]
    })
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: (id) => callActivity(id, 'sub') }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(buttonFrom(vm).disabled).toBe(false)
    expect(vm.setHtmlOnDiagram.mock.calls[0][1].title).toBe('bpmn-viewer.legend.openSubprocess')
  })

  it('should mark a disabled wrapper with a not-allowed cursor', () => {
    const vm = vmWith()
    const registry = {
      getAll: () => [callActivity('call_1', '${subKey}')],
      get: (id) => callActivity(id, '${subKey}')
    }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram.mock.calls[0][1].style.cursor).toBe('not-allowed')
  })

  it('should draw nothing when subprocess links are switched off', () => {
    const vm = vmWith({ badgeOptions: { showCalledProcesses: false } })
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: (id) => callActivity(id, 'sub') }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
  })

  it('should ignore elements that are not call activities', () => {
    const vm = vmWith()
    const registry = { getAll: () => [{ id: 'task_1', type: 'bpmn:UserTask' }], get: () => null }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
  })

  it('should skip a call activity that is not on the diagram', () => {
    const vm = vmWith()
    const registry = { getAll: () => [callActivity('call_1', 'sub')], get: () => null }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
  })

  it('should tolerate a call activity with no businessObject', () => {
    const vm = vmWith()
    const element = { id: 'call_1', type: 'bpmn:CallActivity' }
    const registry = { getAll: () => [element], get: () => element }

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registry)

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
  })

  // A case call names no process: a process link would only ever say "not deployed"
  it('should draw no link on a call activity that calls a case', () => {
    const vm = vmWith()

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', undefined, { 'camunda:caseRef': 'claimCase' })))

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
  })

  // e.g. a deployment's resource preview or the start process preview: nothing to resolve the links against
  it('should draw no links without a process definition', () => {
    const vm = vmWith({ processDefinitionId: undefined })

    BpmnViewer.methods.drawSubprocessLinks.call(vm, registryWith(callActivity('call_1', 'sub')))

    expect(vm.setHtmlOnDiagram).not.toHaveBeenCalled()
    expect(vm.subprocessLinkOverlays).toEqual([])
  })
})

// CIB7-2717: the store is global, so the viewer must only use data loaded for its own definition
describe('BpmnViewer - static called process definitions', () => {
  it('should read the static definitions of the displayed process definition', () => {
    const forDefinition = vi.fn(() => [{ id: 'sub-1' }])
    const vm = { processDefinitionId: 'pd-1', getStaticCalledProcessDefinitionsFor: forDefinition }

    expect(BpmnViewer.computed.staticCalledProcessDefinitions.call(vm)).toEqual([{ id: 'sub-1' }])
    expect(forDefinition).toHaveBeenCalledWith('pd-1')
  })

  // The data can arrive after the diagram was drawn, e.g. when an instance is opened directly
  it('should redraw the call activity links when the static definitions change', () => {
    const vm = { viewer: {}, redrawSubprocessLinks: vi.fn() }

    BpmnViewer.watch.staticCalledProcessDefinitions.call(vm)

    expect(vm.redrawSubprocessLinks).toHaveBeenCalled()
  })

  it('should not redraw before the viewer exists', () => {
    const vm = { viewer: null, redrawSubprocessLinks: vi.fn() }

    BpmnViewer.watch.staticCalledProcessDefinitions.call(vm)

    expect(vm.redrawSubprocessLinks).not.toHaveBeenCalled()
  })

  it('should take the links off the previous diagram when the definition changes', () => {
    const vm = { viewer: {}, diagramOutdated: false, redrawSubprocessLinks: vi.fn() }

    BpmnViewer.watch.processDefinitionId.call(vm, 'pd-2', 'pd-1')

    expect(vm.diagramOutdated).toBe(true)
    expect(vm.redrawSubprocessLinks).toHaveBeenCalled()
  })

  // e.g. a definition set after the diagram was imported for it: there is no other diagram to wait for
  it('should keep the links when a definition is set for the first time', () => {
    const vm = { viewer: {}, diagramOutdated: false, redrawSubprocessLinks: vi.fn() }

    BpmnViewer.watch.processDefinitionId.call(vm, 'pd-1', undefined)

    expect(vm.diagramOutdated).toBe(false)
    expect(vm.redrawSubprocessLinks).not.toHaveBeenCalled()
  })

  // Only the links depend on this data: badges and the activity map stay as they are
  it('should replace only the link overlays on a redraw', () => {
    const overlays = { remove: vi.fn() }
    const registry = {}
    const vm = {
      viewer: { get: (name) => (name === 'overlays' ? overlays : registry) },
      overlayList: ['badge-1', 'link-1', 'badge-2'],
      subprocessLinkOverlays: ['link-1'],
      drawSubprocessLinks: vi.fn()
    }
    vm.cleanDiagramState = BpmnViewer.methods.cleanDiagramState.bind(vm)

    BpmnViewer.methods.redrawSubprocessLinks.call(vm)

    expect(overlays.remove.mock.calls).toEqual([['link-1']])
    expect(vm.overlayList).toEqual(['badge-1', 'badge-2'])
    expect(vm.drawSubprocessLinks).toHaveBeenCalledWith(registry)
  })
})

describe('BpmnViewer - openSubprocess', () => {
  const vmWith = (overrides = {}) => {
    const vm = {
      selectedInstance: { id: 'pi1' },
      $route: { path: '/process', query: {} },
      $router: { push: vi.fn() },
      selectedInstanceActivityHistory: [],
      navigateToSubprocess: vi.fn(),
      viewer: { get: () => ({ get: (id) => ({ id, type: 'bpmn:CallActivity' }) }) },
      selectDiagramElement: vi.fn(),
      ...overrides
    }
    vm.findCalledProcessInstanceId = BpmnViewer.methods.findCalledProcessInstanceId.bind(vm)
    vm.fetchCalledProcessInstanceId = BpmnViewer.methods.fetchCalledProcessInstanceId.bind(vm)
    return vm
  }

  beforeEach(() => {
    vi.spyOn(HistoryService, 'findActivitiesInstancesHistoryWithFilter').mockResolvedValue([])
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  // The call activity started its called instance after the page loaded the instance's history
  it('should ask the engine when the loaded history has no called instance yet', async () => {
    HistoryService.findActivitiesInstancesHistoryWithFilter.mockResolvedValue([
      { activityId: 'call_1', calledProcessInstanceId: 'started-later', startTime: '2026-11-16T12:00:00.000+0000' }
    ])
    const vm = vmWith()

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', { key: 'sub', version: 1 })

    // Only the latest run, however often the call activity ran
    expect(HistoryService.findActivitiesInstancesHistoryWithFilter).toHaveBeenCalledWith({
      processInstanceId: 'pi1', activityType: 'callActivity', activityId: 'call_1',
      sortBy: 'startTime', sortOrder: 'desc', maxResults: 1
    })
    expect(vm.navigateToSubprocess).toHaveBeenCalledWith(null, null, 'started-later')
  })

  // e.g. the user may not read the history (403): the called definition is still known
  it('should open the called definition when the lookup fails', async () => {
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
    HistoryService.findActivitiesInstancesHistoryWithFilter.mockRejectedValue(new Error('forbidden'))
    const vm = vmWith()

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', { key: 'sub', version: 1 })

    expect(vm.navigateToSubprocess).toHaveBeenCalledWith('sub', 1, null)
    expect(consoleError).toHaveBeenCalled()
  })

  it('should show the called process instances tab for an expression when the lookup fails', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    HistoryService.findActivitiesInstancesHistoryWithFilter.mockRejectedValue(new Error('forbidden'))
    const vm = vmWith({ $route: { path: '/process/p/1/pi1', query: {} } })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)

    expect(vm.navigateToSubprocess).not.toHaveBeenCalled()
    expect(vm.$router.push).toHaveBeenCalledWith({ path: '/process/p/1/pi1', query: { tab: 'calledProcessInstances' } })
  })

  // The viewer already has the instance's history, and the instance route needs only the id
  it('should open the called instance by its id without another request', async () => {
    const findHistory = vi.spyOn(HistoryService, 'findProcessesInstancesHistory')
    const vm = vmWith({
      selectedInstanceActivityHistory: [{ activityId: 'call_1', calledProcessInstanceId: 'sub-pi', startTime: '2026-11-16T09:00:00.000+0000' }]
    })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', { key: 'sub', version: 1 })

    expect(vm.navigateToSubprocess).toHaveBeenCalledWith(null, null, 'sub-pi')
    expect(findHistory).not.toHaveBeenCalled()
    expect(HistoryService.findActivitiesInstancesHistoryWithFilter).not.toHaveBeenCalled()
  })

  // Across a daylight saving change the offsets differ, so comparing the times as text picks the wrong run
  it('should compare the start times as moments, not as text', async () => {
    const vm = vmWith({
      selectedInstanceActivityHistory: [
        { activityId: 'call_1', calledProcessInstanceId: 'earlier', startTime: '2026-10-25T02:30:00.000+0200' },
        { activityId: 'call_1', calledProcessInstanceId: 'later', startTime: '2026-10-25T02:10:00.000+0100' }
      ]
    })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)

    expect(vm.navigateToSubprocess).toHaveBeenCalledWith(null, null, 'later')
  })

  // A later run that started nothing (cancelled, waiting on an async job) must not hide an earlier called instance
  it('should open the latest called instance of a call activity that ran several times', async () => {
    const vm = vmWith({
      selectedInstanceActivityHistory: [
        { activityId: 'call_1', calledProcessInstanceId: 'first', startTime: '2026-11-16T08:00:00.000+0000' },
        { activityId: 'call_1', calledProcessInstanceId: 'second', startTime: '2026-11-16T09:00:00.000+0000' },
        { activityId: 'call_1', calledProcessInstanceId: null, startTime: '2026-11-16T10:00:00.000+0000' },
        { activityId: 'other', calledProcessInstanceId: 'other-pi', startTime: '2026-11-16T11:00:00.000+0000' }
      ]
    })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)

    expect(vm.navigateToSubprocess).toHaveBeenCalledWith(null, null, 'second')
  })

  // The instance has not reached the call activity yet, so there is no called instance to open
  it('should open the called definition when the call activity has not run yet', async () => {
    const vm = vmWith()

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', { key: 'sub', version: 1 })

    expect(vm.navigateToSubprocess).toHaveBeenCalledWith('sub', 1, null)
  })

  // No definition the engine resolved and no called instance: the latest version of the name could be undeployed
  // or the wrong version or tenant, so do not guess
  it('should not guess a definition for an unresolved call without a called instance', async () => {
    const vm = vmWith({ $route: { path: '/process/p/1/pi1', query: {} } })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)

    expect(vm.navigateToSubprocess).not.toHaveBeenCalled()
    expect(vm.$router.push).toHaveBeenCalledWith({ path: '/process/p/1/pi1', query: { tab: 'calledProcessInstances' } })
    expect(vm.selectDiagramElement).toHaveBeenCalledWith(expect.objectContaining({ id: 'call_1' }))
  })

  it('should switch to the called process definitions tab for a dynamic call outside an instance', async () => {
    const vm = vmWith({ selectedInstance: null, $route: { path: '/process/p', query: { a: '1' } } })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)

    expect(vm.$router.push).toHaveBeenCalledWith({ path: '/process/p', query: { a: '1', tab: 'calledProcessDefinitions' } })
    expect(vm.selectDiagramElement).toHaveBeenCalledWith(expect.objectContaining({ id: 'call_1' }))
  })

  // The route push is a no-op when the tab is already open; the selection narrows that tab to the call activity
  it('should still select the call activity when its tab is already open', async () => {
    const vm = vmWith({ selectedInstance: null, $route: { path: '/process/p', query: { tab: 'calledProcessDefinitions' } } })

    await BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)

    expect(vm.selectDiagramElement).toHaveBeenCalledWith(expect.objectContaining({ id: 'call_1' }))
  })

  it('should log instead of throwing when the navigation fails', async () => {
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
    const vm = vmWith({
      selectedInstanceActivityHistory: [{ activityId: 'call_1', calledProcessInstanceId: 'sub-pi' }],
      navigateToSubprocess: vi.fn(() => Promise.reject(new Error('down')))
    })

    await expect(BpmnViewer.methods.openSubprocess.call(vm, 'call_1', undefined)).resolves.toBeUndefined()

    expect(consoleError).toHaveBeenCalled()
  })
})

describe('BpmnViewer - findCalledProcessInstanceId', () => {
  it('should be null when the call activity started no called instance', () => {
    const vm = { selectedInstanceActivityHistory: [{ activityId: 'call_1', calledProcessInstanceId: null }] }

    expect(BpmnViewer.methods.findCalledProcessInstanceId.call(vm, 'call_1')).toBeNull()
  })
})

describe('BpmnViewer - selectDiagramElement', () => {
  const element = { id: 'call_1', type: 'bpmn:CallActivity' }
  const vmWith = (overrides = {}) => ({
    $root: { config: { camundaHistoryLevel: 'full' } },
    $emit: vi.fn(),
    activityInstance: null,
    setHighlightedElement: vi.fn(),
    selectActivity: vi.fn(),
    ...overrides
  })

  it('should highlight the activity and select it in the definition view', () => {
    const vm = vmWith()

    BpmnViewer.methods.selectDiagramElement.call(vm, element)

    expect(vm.setHighlightedElement).toHaveBeenCalledWith('call_1')
    expect(vm.selectActivity).toHaveBeenCalledWith({ activityId: 'call_1', listMode: 'all' })
  })

  it('should list only active instances without history', () => {
    const vm = vmWith({ $root: { config: { camundaHistoryLevel: 'none' } } })

    BpmnViewer.methods.selectDiagramElement.call(vm, element)

    expect(vm.selectActivity).toHaveBeenCalledWith({ activityId: 'call_1', listMode: 'active' })
  })

  it('should hand the running child activity to the instance view', () => {
    const child = { activityId: 'call_1', id: 'ai-1' }
    const vm = vmWith({ activityInstance: { childActivityInstances: [child] } })

    BpmnViewer.methods.selectDiagramElement.call(vm, element)

    expect(vm.$emit).toHaveBeenCalledWith('child-activity', child)
    expect(vm.selectActivity).not.toHaveBeenCalled()
  })

  it('should hand the element itself to the instance view when it is not running', () => {
    const vm = vmWith({ activityInstance: { childActivityInstances: [] } })

    BpmnViewer.methods.selectDiagramElement.call(vm, element)

    expect(vm.$emit).toHaveBeenCalledWith('child-activity', element)
  })
})

describe('BpmnViewer - selected instance activity history', () => {
  const history = [
    { processInstanceId: 'pi1', activityId: 'call_1' },
    { processInstanceId: 'pi2', activityId: 'call_1' }
  ]

  it('should keep only the entries of the selected instance', () => {
    const vm = { selectedInstance: { id: 'pi2' }, activityInstanceHistory: history }

    expect(BpmnViewer.computed.selectedInstanceActivityHistory.call(vm)).toEqual([history[1]])
  })

  it('should be empty without a selected instance or history', () => {
    expect(BpmnViewer.computed.selectedInstanceActivityHistory.call({ selectedInstance: null, activityInstanceHistory: history })).toEqual([])
    expect(BpmnViewer.computed.selectedInstanceActivityHistory.call({ selectedInstance: { id: 'pi1' }, activityInstanceHistory: null })).toEqual([])
  })

  // Text, so the links are redrawn only when the call activities with a called instance change
  it('should key the call activities that started a called instance', () => {
    const vm = {
      selectedInstanceActivityHistory: [
        { activityId: 'call_b', calledProcessInstanceId: 'x' },
        { activityId: 'call_a', calledProcessInstanceId: 'y' },
        { activityId: 'call_a', calledProcessInstanceId: 'z' },
        { activityId: 'task_1' }
      ]
    }

    expect(BpmnViewer.computed.calledInstanceActivitiesKey.call(vm)).toBe('call_a,call_b')
  })

  it('should redraw the call activity links when that key changes', () => {
    const vm = { viewer: {}, redrawSubprocessLinks: vi.fn() }

    BpmnViewer.watch.calledInstanceActivitiesKey.call(vm)

    expect(vm.redrawSubprocessLinks).toHaveBeenCalled()
  })

  it('should not redraw before the viewer exists', () => {
    const vm = { viewer: null, redrawSubprocessLinks: vi.fn() }

    BpmnViewer.watch.calledInstanceActivitiesKey.call(vm)

    expect(vm.redrawSubprocessLinks).not.toHaveBeenCalled()
  })
})

describe('BpmnViewer - focus ring of the diagram', () => {
  /** diagram-js focuses its canvas on every click, so the ring is for the keyboard only (CIB7-3107). */
  it('hides the ring of a clicked diagram while mounted, and stops when unmounted', () => {
    const diagram = document.createElement('div')
    const vm = {
      $refs: { diagram },
      ensureElementTemplatesLoaded: vi.fn(),
      setDiagramReady: vi.fn()
    }
    BpmnViewer.mounted.call(vm)

    diagram.dispatchEvent(new Event('pointerdown'))
    expect(diagram.classList.contains('pointer-focus')).toBe(true)

    BpmnViewer.beforeUnmount.call(vm)
    expect(diagram.classList.contains('pointer-focus')).toBe(false)
    diagram.dispatchEvent(new Event('pointerdown'))
    expect(diagram.classList.contains('pointer-focus')).toBe(false)
  })
})
