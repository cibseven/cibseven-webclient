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
  <div class="h-100 position-relative" :style="collapsedSidebarGutterStyle">
    <BWaitingBox
      v-if="loader"
      class="h-100"
      ref="loader"
      styling="width:25%;height:25%;align-items:center;justify-content:center;position:absolute;top:36%;right:36%"
    />
    <div :class="loader ? 'invisible' : 'visible'" class="h-100">
      <div class="h-100 cib-diagram-canvas" ref="diagram"></div>

      <!-- Renders nothing of its own: a contribution works on the viewer it is handed -->
      <PluginSlot v-if="viewerReady" name="dmn-viewer"
        :params="{ viewer: viewer, container: $refs.diagram, activeView: activeView }"></PluginSlot>

      <!-- Zoom Controls -->
      <div v-if="isDrdView" class="btn-group-vertical position-absolute" style="right:15px; bottom:140px;">
        <b-button size="sm" variant="light" :title="$t('dmn-viewer.zoomIn')" @click="zoomIn">
          <span class="mdi mdi-18px mdi-plus"></span>
        </b-button>
        <b-button size="sm" variant="light" :title="$t('dmn-viewer.zoomOut')" @click="zoomOut">
          <span class="mdi mdi-18px mdi-minus"></span>
        </b-button>
        <b-button size="sm" variant="light" :title="$t('dmn-viewer.resetZoom')" @click="resetZoom">
          <span class="mdi mdi-18px mdi-target"></span>
        </b-button>
      </div>
    </div>
  </div>
</template>

<script>
// Import dmn-js with full modeling capability
import DmnJS from 'dmn-js'

// UI loading indicator
import { BWaitingBox } from '@cib/common-frontend'
import PluginSlot from '@/components/common/PluginSlot.vue'
import { keyboardOnlyFocusRing } from '@/utils/canvasFocus.js'
import { mapActions } from 'vuex'

// Required styles
import 'dmn-js/dist/assets/diagram-js.css'
import 'dmn-js/dist/assets/dmn-js-shared.css'
import 'dmn-js/dist/assets/dmn-js-decision-table.css'
import 'dmn-js/dist/assets/dmn-js-drd.css'
import 'dmn-js/dist/assets/dmn-js-literal-expression.css'
import 'dmn-js/dist/assets/dmn-font/css/dmn.css'

// Navigation modules for zoom/pan
import zoomScrollModule from 'diagram-js/lib/navigation/zoomscroll'
import moveCanvasModule from 'diagram-js/lib/navigation/movecanvas'

export default {
  name: 'DmnViewer',
  components: { BWaitingBox, PluginSlot },
  props: {
    sidebarLeftOpen: { type: Boolean, default: true }
  },
  emits: ['view-changed', 'viewbox-changed'],
  computed: {
    collapsedSidebarGutterStyle() {
      return this.sidebarLeftOpen ? {} : { paddingLeft: '40px' }
    }
  },
  data() {
    return {
      viewer: null,
      loader: true,
      isDrdView: true,
      overlayList: [],
      viewboxChangeTimer: null,
      viewboxListenerViewer: null,
      // What the dmn-viewer slot is handed: the viewer exists only after mount, and the view
      // changes as the user moves between the DRD and a decision
      viewerReady: false,
      activeView: null
    }
  },
  mounted() {
    // Initialize viewer with zoom and pan support
    this.viewer = new DmnJS({
      container: this.$refs.diagram,
      keyboard: { bindTo: window },
      drd: {
        additionalModules: [zoomScrollModule, moveCanvasModule]
      }
    })
    this.stopFocusRing = keyboardOnlyFocusRing(this.$refs.diagram)
    // Listen for view changes
    this.viewer.on('views.changed', data => this.onViewsChanged(data))
    this.viewerReady = true
  },
  methods: {
    ...mapActions('diagram', ['setDiagramReady']),
    onViewsChanged(data) {
      if (data?.activeView?.type === 'drd') {
        this.isDrdView = true
        this.attachViewboxListener()
      } else {
        this.isDrdView = false
      }
      // A contribution of the dmn-viewer slot re-applies itself when this changes
      this.activeView = data?.activeView ?? null
      // Emit the view change event so plugins can react
      this.$emit('view-changed', {
        activeView: data?.activeView,
        isDrdView: this.isDrdView
      })
    },
    // dmn-js opens the DRD when the file has one, the first decision otherwise. decisionId (the key of
    // a decision definition) opens that decision instead, if the file has it.
    showDiagram(xml, decisionId) {
      this.setDiagramReady(false)
      this.loader = true
      return this.viewer.importXML(xml).then(() => {
        const shown = this.viewer.getActiveView()
        const view = decisionId && this.viewer.getViews().find(v => v.element?.id === decisionId)
        if (!view || view === shown) return
        // dmn-js has already cleared the view it showed, so a decision that fails to render would leave an empty pane
        return this.viewer.open(view).catch(err => {
          console.error(`Error opening decision ${decisionId}:`, err)
          return this.viewer.open(shown)
        })
      }).then(() => {
        // Auto-fit the viewport; only the DRD has a canvas, a decision table has none
        this.viewer.getActiveViewer()?.get('canvas', false)?.zoom('fit-viewport')
        return new Promise(resolve => {
          setTimeout(() => {
            this.loader = false
            this.setDiagramReady(true)
            resolve()
          }, 500)
        })
      }).catch(err => {
        console.error('Error loading DMN diagram:', err)
        // Use store instead of emitting
        this.setDiagramReady(false)
        this.loader = false
      })
    },
    // The drd sub-viewer only exists once its view is opened, so we attach lazily
    // here rather than in mounted(); the guard below keeps it a no-op afterwards.
    attachViewboxListener() {
      const activeViewer = this.viewer.getActiveViewer()
      if (!activeViewer || this.viewboxListenerViewer === activeViewer) return
      this.viewboxListenerViewer = activeViewer
      activeViewer.get('eventBus').on('canvas.viewbox.changed', () => {
        clearTimeout(this.viewboxChangeTimer)
        this.viewboxChangeTimer = setTimeout(() => {
          this.$emit('viewbox-changed', activeViewer.get('canvas').viewbox())
        }, 300)
      })
    },
    // Only the DRD has a canvas; a decision table has none to restore
    setViewbox(viewbox) {
      this.viewer?.getActiveViewer()?.get('canvas', false)?.viewbox(viewbox)
    },
    // Method to add HTML overlays to DMN elements
    setHtmlOnDiagram(elementId, html, position) {
      // In DMN.js, we need to get the active viewer first
      const activeViewer = this.viewer?.getActiveViewer()
      if (!activeViewer) {
        return null
      }
      // Then get the overlays service from the active viewer
      const overlays = activeViewer.get('overlays')
      if (!overlays) {
        return null
      }
      const overlayId = overlays.add(elementId, { position, html })
      this.overlayList.push(overlayId)
      return overlayId
    },
    // Method to clean overlays from DMN diagram
    cleanDiagramState(overlayList) {
      const activeViewer = this.viewer?.getActiveViewer()
      if (!activeViewer) return
      const overlays = activeViewer.get('overlays')
      if (!overlays) return
      const list = overlayList || this.overlayList
      list.forEach(overlayId => overlays.remove(overlayId))
      list.splice(0, list.length)
    },
    // Zoom controls
    zoomIn() {
      this.viewer.getActiveViewer()?.get('zoomScroll')?.stepZoom(1)
    },
    zoomOut() {
      this.viewer.getActiveViewer()?.get('zoomScroll')?.stepZoom(-1)
    },
    resetZoom() {
      this.viewer.getActiveViewer()?.get('canvas', false)?.zoom('fit-viewport')
    },
    getBadgeOverlayHtml(number, classes, type, elementId) {
      // Options are:
      // - 'bpmn-viewer.legend.runningInstances'
      // - 'bpmn-viewer.legend.openIncidents'
      // - 'bpmn-viewer.legend.closedIncidents'
      // - 'bpmn-viewer.legend.activitiesHistory'
      // - 'bpmn-viewer.legend.canceledInstances'      
      const title = this.$t('dmn-viewer.legend.' + type)
      const styleStr = "width: max-content; cursor: pointer;"
      return `
        <span
          data-element-id="${elementId || ''}"
          data-type="${type || ''}"
          class="position-absolute"
          style="${styleStr}"
          title="${title}"
        >
          <span class="badge rounded-pill border border-dark px-2 py-1 me-1 ${classes}">
            ${number}
          </span>
        </span>
      `
    }
  },
  beforeUnmount() {
    this.stopFocusRing?.()
    this.setDiagramReady(false)
    clearTimeout(this.viewboxChangeTimer)
    if (this.viewer) {
      this.viewer.destroy()
    }
  }
}
</script>
