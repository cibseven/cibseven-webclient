<!--

    Copyright CIB software GmbH and/or licensed to CIB software GmbH
    under one or more contributor license agreements. See the NOTICE file
    distributed with this work for additional information regarding copyright
    ownership. CIB software licenses this file to you under the Apache License,
    Version 2.0; you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

         http://www.apache.org/licenses/LICENSE-2.0

     Unless required by applicable law or agreed to in writing, software
     distributed under the License is distributed on an "AS IS" BASIS,
     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
     See the License for the specific language governing permissions and
     limitations under the License.

-->
<template>
  <div v-if="process" class="h-100">
    <!-- Breadcrumb for parent process navigation -->
    <ol v-if="parentProcess" class="breadcrumb m-0 d-flex align-items-center w-100 ps-3" style="min-height: 40px; line-height: 20px;">
      <li class="breadcrumb-item">
        <router-link
          :to="{
            path: `/seven/auth/process/${parentProcess.key}/${parentProcess.version}`,
            query: {
              ...Object.fromEntries(
                Object.entries($route.query).filter(([key]) => !['tab', 'parentProcessDefinitionId'].includes(key))
              )
            }
          }"
          class="text-decoration-none d-flex align-items-center fw-bold text-info">
          {{ parentProcess.name || parentProcess.key }}
        </router-link>
      </li>
      <li class="breadcrumb-item active d-flex align-items-center" aria-current="page">
        <span class="fw-bold">{{ process.name || process.key }}</span>
      </li>
    </ol>

    <ViewerFrame :resizerMixin="this">
      <component :is="BpmnViewerPlugin" v-if="BpmnViewerPlugin" ref="diagram" @task-selected="selectTask($event)" @activity-map-ready="activityMap = $event"
        @viewbox-changed="onViewboxChanged"
        :process-definition-id="process.id" :activity-instance="activityInstance" :activity-instance-history="activityInstanceHistory" :statistics="process.statistics"
        :use-runtime-stats="useRuntimeStats" :runtime-activity-id="runtimeActivityId"
        :active-tab="activeTab" class="h-100">
      </component>
      <BpmnViewer v-else ref="diagram"
        :process-definition-id="process.id"
        :activity-instance="activityInstance"
        :activity-instance-history="activityInstanceHistory"
        :statistics="process.statistics"
        :use-runtime-stats="useRuntimeStats"
        :runtime-activity-id="runtimeActivityId"
        :selected-instance="null"
        :active-tab="activeTab"
        @task-selected="selectTask($event)"
        @activity-map-ready="activityMap = $event"
        @viewbox-changed="onViewboxChanged"
        class="h-100">
      </BpmnViewer>
    </ViewerFrame>

    <div class="position-absolute w-100" style="left: 0; z-index: 2" :style="'height: '+ tabsAreaHeight +'px; top: ' + (bottomContentPosition - tabsAreaHeight + 1) + 'px; ' + toggleTransition">
      <div class="d-flex align-items-end">
        <ScrollableTabsContainer :tabs-area-height="tabsAreaHeight" :active-tab="activeTab">
          <component :is="ProcessInstancesTabsPlugin" v-if="ProcessInstancesTabsPlugin" v-model="activeTab" />
          <ProcessInstancesTabs v-else v-model="activeTab" />
        </ScrollableTabsContainer>
      </div>
    </div>

    <div ref="rContent" class="position-absolute w-100 overflow-hidden border-top" style="left: 0; bottom: 0" :style="'top: ' + bottomContentPosition + 'px; ' + toggleTransition">
      <div class="bg-white position-absolute w-100" style="top: 0px; left: 0; bottom: 0" @scroll="handleScroll"
        :class="[
          (matchedDeepLink || ['incidents', 'jobDefinitions'].includes(activeTab)) ? '' : 'overflow-y-scroll',
        ]"
      >
        <template v-if="isInstancesView">
          <div ref="filterTable" class="d-flex w-100 m-0 p-0">

            <div v-if="ProcessInstancesSearchBoxPlugin" class="col-12 p-2 d-flex align-items-start">
              <div class="flex-grow-1" style="min-width: 0">
                <component :is="ProcessInstancesSearchBoxPlugin"
                  :query="computedFilter"
                  @change-query-object="changeFilter"
                ></component>
              </div>
              <div class="flex-shrink-0 ms-2">
                <ProcessDefinitionInstancesActionsGroup
                  :has-instances="hasInstances"
                  @export-instances="$emit('export-instances')" />
              </div>
            </div>
            <div v-else class="col-12 p-3 d-flex align-items-center gap-3">
              <div class="flex-grow-1 d-flex align-items-center" style="min-width: 0">
                <SearchInput input-id="process-instances-search" size="sm" @update:model-value="value => onInput(value.trim())"/>
                <b-button size="sm" variant="light" @click="$refs.sortModal.show()" class="ms-1 border"><span class="mdi mdi-sort" style="line-height: initial"></span></b-button>
              </div>

              <b-form-checkbox
                v-model="unfinishedFilter"
                class="flex-shrink-0 text-nowrap d-flex align-items-center"
                switch
                :title="$t('process-instance.onlyUnfinished.tooltip')"
              >
              {{ $t('process-instance.onlyUnfinished.title') }}
              </b-form-checkbox>

              <RemovableBadge v-if="selectedActivityId"
                @on-remove="removeSelectedActivityBadge"
                :tooltip-remove="$t('process.activityIdBadge.remove')"
                :label="$t('process.activityIdBadge.title.' + selectedActivityInstancesListMode, { activityId: selectedActivityId })"
                :tooltip="$t('process.activityIdBadge.tooltip.' + selectedActivityInstancesListMode, { activityId: selectedActivityId })"/>

              <div class="flex-shrink-0">
                <ProcessDefinitionInstancesActionsGroup
                  :has-instances="hasInstances"
                  @export-instances="$emit('export-instances')" />
              </div>
            </div>

          </div>
          <InstancesTable ref="instancesTable"
            :scrollable-area="$refs.rContent"
            :process="process"
            :sortByDefaultKey="sortByDefaultKey"
            :sortDesc="sortDesc"
            :sorting="sorting"
            :tenant-id="tenantId"
            :filter="computedFilter"
            @load-statistics="syncStatisticsWithInstances"
            @instance-deleted="$emit('instance-deleted')"
            @filter-instances="$emit('filter-instances', $event)"
          ></InstancesTable>
        </template>
        <IncidentsTable v-else-if="activeTab === 'incidents'"
          :process="process"
          :activity-instance="activityInstance"
          :tenant-id="tenantId"
        />
        <JobDefinitionsTable v-else-if="activeTab === 'jobDefinitions'"
          :process="process" />
        <CalledProcessDefinitionsTable v-else-if="activeTab === 'calledProcessDefinitions'" :process="process" />
        <DeepLinkFrame v-else-if="matchedDeepLink" :link="matchedDeepLink" :params="matchedDeepLinkParams"></DeepLinkFrame>
        <component :is="ProcessInstancesTabsContentPlugin" v-if="ProcessInstancesTabsContentPlugin" :process="process" :active-tab="activeTab"></component>
        <PluginSlot name="process-definition-tab" :only="activeTab"
          :params="{ process: process, tenantId: tenantId }"></PluginSlot>
      </div>
    </div>

    <SuccessAlert ref="messageCopy"> {{ $t('process.copySuccess') }} </SuccessAlert>
    <MultisortModal ref="sortModal" :sortKeys="['businessKey', 'startTime', 'endTime', 'instanceId']" :prefix="'process.'" @apply-sorting="applySorting"></MultisortModal>
  </div>
</template>

<script>
import { ProcessService } from '@/services.js'
import BpmnViewer from '@/components/process/BpmnViewer.vue'
import InstancesTable from '@/components/process/tables/InstancesTable.vue'
import JobDefinitionsTable from '@/components/process/tables/JobDefinitionsTable.vue'
import IncidentsTable from '@/components/process/tables/IncidentsTable.vue'
import MultisortModal from '@/components/process/modals/MultisortModal.vue'
import CalledProcessDefinitionsTable from '@/components/process/tables/CalledProcessDefinitionsTable.vue'
import resizerMixin from '@/components/process/mixins/resizerMixin.js'
import copyToClipboardMixin from '@/mixins/copyToClipboardMixin.js'
import tabUrlMixin from '@/components/process/mixins/tabUrlMixin.js'
import bpmnViewportPersistenceMixin from '@/components/process/mixins/bpmnViewportPersistenceMixin.js'
import viewerFrameSizePersistenceMixin from '@/components/process/mixins/viewerFrameSizePersistenceMixin.js'
import { debounce } from '@/utils/debounce.js'
import { SuccessAlert, BWaitingBox } from '@cib/common-frontend'
import ProcessInstancesTabs, { RESERVED_TAB_IDS } from '@/components/process/ProcessInstancesTabs.vue'
import ScrollableTabsContainer from '@/components/common-components/ScrollableTabsContainer.vue'
import ViewerFrame from '@/components/common-components/ViewerFrame.vue'
import RemovableBadge from '@/components/common-components/RemovableBadge.vue'
import DeepLinkFrame from '@/components/common-components/DeepLinkFrame.vue'
import PluginSlot from '@/components/common/PluginSlot.vue'
import ProcessDefinitionInstancesActionsGroup from '@/components/process/action-group/ProcessDefinitionInstancesActionsGroup.vue'
import { getDeepLinkEntries, processDefinitionDeepLinkParams } from '@/utils/deepLinks.js'
import { mapGetters, mapActions } from 'vuex'
import SearchInput from '@/components/common-components/SearchInput.vue'

// Tabs that show runtime data only. The diagram's history badges are not shown on them, and the
// historic activity statistics behind those badges aggregate over the whole history of the
// definition, so the request is deferred until a tab that needs it becomes active.
//
// The incidents tab is one of them so that its diagram counts every open incident. Taken from the
// history those counts answer for a slice of the process instances - all of them only at the cost
// of the whole-history request - and an incident the operator cannot see on the tab they opened to
// find it is worse than a missing finished count.
const RUNTIME_ONLY_TABS = ['instances-runtime', 'incidents']

export default {
  name: 'ProcessInstancesView',
  components: { InstancesTable, JobDefinitionsTable, BpmnViewer, MultisortModal,
     SuccessAlert, BWaitingBox, IncidentsTable, CalledProcessDefinitionsTable,
     ProcessInstancesTabs, ScrollableTabsContainer, ViewerFrame, RemovableBadge, DeepLinkFrame, ProcessDefinitionInstancesActionsGroup, PluginSlot, SearchInput },
  inject: ['loadProcesses', 'currentLanguage'],
  mixins: [resizerMixin, copyToClipboardMixin, tabUrlMixin, bpmnViewportPersistenceMixin, viewerFrameSizePersistenceMixin],
  emits: ['task-selected', 'filter-instances', 'instance-deleted', 'export-instances'],
  props: {
    process: Object,
    activityInstance: Object,
    activityInstanceHistory: Array,
    loading: Boolean,
    processKey: String,
    versionIndex: { type: String, default: '' },
    tenantId: String,
    filter: {
      type: Object,
      default: () => ({})
    },
    parentProcess: Object
  },
  data: function() {
    return {
      selectedInstance: null,
      topBarHeight: 0,
      events: {},
      usages: [],
      sortByDefaultKey: 'startTime',
      sorting: false,
      sortDesc: true,
      statisticsSyncScheduled: false
    }
  },
  watch: {
    'process.id': {
      //TODO: Refactor to fetch from store
      handler: async function(newId, oldId) {
        if (newId && newId !== oldId) {
          this.clearHistoricActivityStatistics()
          await this.loadStaticCalledProcessDefinitions({ processDefinitionId: this.process.id })
          ProcessService.fetchDiagram(newId).then(response => {
            this.$refs.diagram.showDiagram(response.bpmn20Xml, this.selectedActivityId).then(() => this.restoreViewboxIfSaved())
            this.setDiagramXml(response.bpmn20Xml)
          })
        }
        this.clearActivitySelection()
        this.changeTab({ id: this.$route.query.tab || this.defaultTab })
        this.scheduleStatisticsSync()
      }
    },
    activeTab: function() {
      this.scheduleStatisticsSync()
    },
    parentProcess: {
      handler: function(newVal) {
        if (newVal) {
          this.topBarHeight = 40
        } else {
          this.topBarHeight = 0
        }
      },
      immediate: true
    }
  },
  mounted: function() {
    // Drop what the previous view left in the store - a single instance's statistics, when we
    // arrived from the instance view - before deciding what this tab needs.
    this.clearHistoricActivityStatistics()
    this.scheduleStatisticsSync()
    this.loadStaticCalledProcessDefinitions({ processDefinitionId: this.process.id })
    ProcessService.fetchDiagram(this.process.id).then(response => {
      setTimeout(() => {
        this.$refs.diagram.showDiagram(response.bpmn20Xml, this.selectedActivityId).then(() => this.restoreViewboxIfSaved())
        this.setDiagramXml(response.bpmn20Xml)
      }, 100)
    })
  },
  computed: {
    /**
     * The tab the view opens on when the URL names none. Configurable, because the tab that is
     * cheapest to open differs per installation: EE adds a runtime instance list and sets it here,
     * while an installation without that tab stays on the historic one.
     *
     * A configured tab that this build cannot render would leave the content area empty, so it is
     * only honoured when a tabs plugin is present - that plugin is what contributes the extra tab.
     */
    defaultTab: function() {
      const configured = this.$root.config?.processDefinition?.instances?.defaultTab
      if (!configured) return 'instances'
      if (RESERVED_TAB_IDS.includes(configured) || this.ProcessInstancesTabsPlugin) return configured
      return 'instances'
    },
    /**
     * Whether the active tab shows history badges on the diagram. False means nothing requests the
     * historic activity statistics, which is the whole-history query this view used to fire on open.
     */
    historicStatisticsNeeded: function() {
      return !RUNTIME_ONLY_TABS.includes(this.activeTab)
    },
    unfinishedFilter: {
    get: function() {
      return this.filter?.unfinished ?? false
    },
    set: function(newVal) {
      this.$emit('filter-instances', {
      ...this.computedFilter,
      unfinished: newVal ? true : undefined
      })
    }
    },
    ProcessInstancesSearchBoxPlugin: function() {
      return this.$options.components && this.$options.components.ProcessInstancesSearchBoxPlugin
        ? this.$options.components.ProcessInstancesSearchBoxPlugin
        : null
    },
    computedFilter() {
      const result = {
        ...this.filter,
      }

      // append `selectedActivityId` into activityIdIn array
      if (this.selectedActivityId) {

        // clean up
        delete result.executedActivityIdIn
        delete result.activityIdIn
        delete result.activeOrExecutedActivityIdIn

        switch (this.selectedActivityInstancesListMode) {
          case 'executed':
            result.executedActivityIdIn = [this.selectedActivityId]
            break
          case 'active':
            result.activityIdIn = [this.selectedActivityId]
            break
          default:
            result.activeOrExecutedActivityIdIn = [this.selectedActivityId]
            break
        }
      }

      return result
    },
    // Runtime statistics ignore the filter; neither `unfinished` nor an active selected activity narrow its tokens
    isUnfiltered() {
      const ignored = this.selectedActivityId ? ['unfinished', 'activityIdIn', 'activeOrExecutedActivityIdIn'] : ['unfinished']
      return Object.entries(this.computedFilter)
        .filter(([key]) => !ignored.includes(key))
        .every(([, value]) => value === false || (value ?? '').length === 0)
    },
    useRuntimeStats() {
      return this.isUnfiltered && !this.selectedActivityId
    },
    runtimeActivityId() {
      return this.isUnfiltered ? this.selectedActivityId : null
    },
    ProcessInstancesTabsContentPlugin: function() {
      return this.$options.components && this.$options.components.ProcessInstancesTabsContentPlugin
        ? this.$options.components.ProcessInstancesTabsContentPlugin
        : null
    },
    ProcessInstancesTabsPlugin: function() {
      return this.$options.components && this.$options.components.ProcessInstancesTabsPlugin
        ? this.$options.components.ProcessInstancesTabsPlugin
        : null
    },
    BpmnViewerPlugin: function() {
      return this.$options.components && this.$options.components.BpmnViewerPlugin
        ? this.$options.components.BpmnViewerPlugin
        : null
    },
    matchedDeepLink() {
      return getDeepLinkEntries(this.$root.config, 'processDefinition', RESERVED_TAB_IDS)
        .filter(entry => entry.type === 'tab')
        .find(entry => entry.id === this.activeTab)
    },
    matchedDeepLinkParams() {
      return processDefinitionDeepLinkParams(this.process, this.currentLanguage())
    },
    processName: function() {
      return this.process.name !== null ? this.process.name : this.process.key
    },
    isInstancesView: function() {
      return this.activeTab === 'instances'
    },
    ...mapGetters(['selectedActivityId', 'selectedActivityInstancesListMode']),
    ...mapGetters('instances', ['instances']),
    hasInstances: function() {
      return this.instances?.length > 0
    },
  },
  methods: {
    ...mapActions(['clearActivitySelection', 'setHighlightedElement', 'setDiagramXml', 'clearHistoricActivityStatistics','loadHistoricActivityStatisticsForInstances', 'loadStatistics']),
    ...mapActions('calledProcessDefinitions', ['loadStaticCalledProcessDefinitions']),
    applySorting: function(sortingCriteria) {
      this.sorting = true
      this.sortDesc = null
      this.sortByDefaultKey = ''

      // Apply sorting via backend by reloading data with sorting criteria
      if (this.$refs.instancesTable) {
        this.$refs.instancesTable.applySorting(sortingCriteria)
      }

      this.$nextTick(() => {
        this.sorting = false
        this.sortDesc = true
      })
    },
    selectTask: function(event) {
      this.$emit('task-selected', event);
    },
    refreshDiagram: function() {
      this.$refs.diagram.cleanDiagramState()
      this.$refs.diagram.drawDiagramState()
    },
    // The definition was suspended or activated, together with its instances
    refreshInstances: function() {
      this.$refs.instancesTable?.loadInstancesData()
    },
    handleScroll: function(el) {
      if (this.isInstancesView) this.handleScrollProcesses(el)
    },
    handleScrollProcesses: function(el) {
      // Check if we're near the bottom and can load more data
      const scrollThreshold = 100 // Load more when within 100px of bottom
      const nearBottom = (el.target.scrollTop + el.target.clientHeight + scrollThreshold) >= el.target.scrollHeight

      if (nearBottom && this.$refs.instancesTable) {
        // Let InstancesTable handle the logic of whether to load more
        this.$refs.instancesTable.showMore()
      }
    },
    changeFilter: function(queryObject) {
      if (!queryObject.activityIdIn) {
        this.clearActivitySelection()
      }
      this.$emit('filter-instances', queryObject)
    },
     syncStatisticsWithInstances: function(filter) {
      if (!this.process?.id) return
      this.loadHistoricActivityStatisticsForInstances({ processDefinitionId: this.process.id, filter})
      // Running tokens and open incidents come from runtime, so they must refresh together with history
      this.loadStatistics(this.process)
    },
    /**
     * Decides in one place what the active tab needs, so that a tab switch, a version switch and
     * the first mount cannot disagree - the single sync point CIB7-1895 gave ProcessDefinitionView.
     *
     * The active tab changes several times within one tick on the way into this view: tabUrlMixin
     * assigns it in created(), a tabs plugin may redirect from its own mounted() - which runs
     * before ours, being a child - and the process.id watcher re-reads it from the URL. Acting on
     * an intermediate value would fire the whole-history request for a tab that is about to be
     * replaced, which is exactly what deferring it is meant to avoid, so the decision waits one
     * tick, by which point the tab has settled.
     */
    scheduleStatisticsSync: function() {
      if (this.statisticsSyncScheduled) return
      this.statisticsSyncScheduled = true
      this.$nextTick(() => {
        this.statisticsSyncScheduled = false
        this.syncStatisticsForActiveTab()
      })
    },
    /**
     * The instances tab is left out on purpose: its table requests the statistics together with its
     * own rows (`@load-statistics`), so loading them here as well would send the query twice.
     */
    syncStatisticsForActiveTab: function() {
      if (!this.historicStatisticsNeeded) {
        this.clearHistoricActivityStatistics()
        return
      }
      if (this.isInstancesView) return
      this.syncStatisticsWithInstances(this.computedFilter)
    },
    onInput: debounce(800, function(freeText) {
      this.$emit('filter-instances', {
        ...this.computedFilter,
        editField: freeText,
      })
    }),
    removeSelectedActivityBadge: function() {
      this.clearActivitySelection()
      this.setHighlightedElement('')
    }
  }
}
</script>
