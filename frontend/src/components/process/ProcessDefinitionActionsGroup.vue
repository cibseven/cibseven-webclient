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
  <div class="d-inline-block">
    <ActionsGroup :actions="actions" :pinned-buttons="1" :inline-text="true" :label="$t('process.actions')" />
    <component :is="ProcessActionsPlugin" v-if="ProcessActionsPlugin" :process="process" @actions="pluginActions = $event"></component>
  </div>
</template>

<script>
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'
import { permissionsMixin } from '@/permissions.js'
import navigationPermissionsMixin from '@/mixins/navigationPermissionsMixin.js'
import { getServicesBasePath } from '@/services.js'
import { getDeepLinkEntries, resolveDeepLinkLabel, buildDeepLinkUrl } from '@/utils/deepLinks.js'

/**
 * The actions of a process definition (CIB7-2120): suspend or activate, download the BPMN,
 * open it in the modeler, show the deployment, the configured deep links and the actions of
 * an optional `ProcessActionsPlugin`.
 *
 * Suspend and activate need a confirmation that the parent view owns, so they are emitted.
 *
 * Extension point: a `ProcessActionsPlugin` component added to this component (e.g. by the
 * EE overlay) is rendered with the prop `process` and emits `actions` with a list of
 * ActionsGroup actions, see ActionsGroup.vue. It renders no buttons of its own, only what
 * its actions need, such as dialogs.
 */
export default {
  name: 'ProcessDefinitionActionsGroup',
  components: { ActionsGroup },
  mixins: [permissionsMixin, navigationPermissionsMixin],
  emits: ['suspend', 'activate'],
  props: {
    process: { type: Object, required: true },
    // Parameters of the deep link URLs
    deepLinkParams: { type: Object, default: () => ({}) },
  },
  data() {
    return {
      pluginActions: []
    }
  },
  computed: {
    ProcessActionsPlugin() {
      return this.$options.components?.ProcessActionsPlugin ?? null
    },
    actions() {
      return [
        this.stateAction,
        { key: 'downloadBpmn',
          title: this.$t('process.downloadBpmn'),
          icon: 'mdi-download',
          group: 'process',
          action: () => this.downloadBpmn(),
        },
        { key: 'openModeler',
          title: this.$t('process.openModeler'),
          icon: 'mdi-pencil-outline',
          group: 'process',
          isVisible: () => !!this.permissionsModeler,
          action: { name: 'modeler', query: { processId: this.process.id, type: 'bpmn' } },
        },
        { key: 'showDeployment',
          title: this.$t('process.showDeployment'),
          icon: 'mdi-file-eye-outline',
          group: 'process',
          action: { path: '/seven/auth/deployments/' + this.process.deploymentId },
        },
        ...this.pluginActions.map(action => ({ group: 'plugin', ...action })),
        ...this.deepLinkActions
      ]
    },
    stateAction() {
      return this.process.suspended === 'false'
        ? { key: 'suspend', title: this.$t('process.suspendProcess'), icon: 'mdi-pause-circle-outline', group: 'process',
          action: () => this.$emit('suspend') }
        : { key: 'activate', title: this.$t('process.activateProcess'), icon: 'mdi-play-circle-outline', group: 'process',
          action: () => this.$emit('activate') }
    },
    deepLinkActions() {
      return getDeepLinkEntries(this.$root.config, 'processDefinition')
        .filter(entry => entry.type === 'button')
        .map(entry => {
          const title = resolveDeepLinkLabel(this.$t, entry)
          const url = buildDeepLinkUrl(entry.url, this.deepLinkParams)
          return {
            key: 'deepLink-' + entry.id,
            title,
            tooltip: this.$t('deepLink.tooltip', { text: title, url }),
            icon: entry.icon || 'mdi-checkbox-marked-circle-plus-outline',
            group: 'deepLinks',
            action: url,
            target: entry.target || '_blank'
          }
        })
    }
  },
  methods: {
    downloadBpmn() {
      const filename = this.process.resource.substring(this.process.resource.lastIndexOf('/') + 1)
      window.location.href = getServicesBasePath() + '/process/' + this.process.id + '/data?filename=' + filename +
        '&token=' + this.$root.user.authToken
    }
  }
}
</script>
