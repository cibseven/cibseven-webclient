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
    <ActionsGroup :actions="actions" :pinned-buttons="1" :inline-text="!smallDisplay" :tooltip="$t('actionsGroup.tooltip.process-definition')" />

    <ConfirmDialog ref="confirmActivate" @ok="setSuspended(false)" :ok-title="$t('process-instance.jobDefinitions.activate')">
      <p>{{ $t('process.confirm.activate') }}</p>
      <p>{{ $t('process.name') }}: <strong>{{ process.name }}</strong><br>
        {{ $t('process-instance.details.version') }}: <strong>{{ process.version }}</strong>
      </p>
    </ConfirmDialog>
    <ConfirmDialog ref="confirmSuspend" @ok="setSuspended(true)" :ok-title="$t('process-instance.jobDefinitions.suspend')">
      <p>{{ $t('process.confirm.suspend') }}</p>
      <p>{{ $t('process.name') }}: <strong>{{ process.name }}</strong><br>
        {{ $t('process-instance.details.version') }}: <strong>{{ process.version }}</strong>
      </p>
    </ConfirmDialog>
    <SuccessAlert top="0" style="z-index: 1031" ref="success"> {{ $t('alert.successOperation') }}</SuccessAlert>
    <!-- what the extra actions of a wrapping component need, e.g. their dialogs -->
    <slot></slot>
  </div>
</template>

<script>
import { SuccessAlert, ConfirmDialog } from '@cib/common-frontend'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'
import SmallDisplay from '@/components/common-components/SmallDisplay.js'
import { permissionsMixin } from '@/permissions.js'
import navigationPermissionsMixin from '@/mixins/navigationPermissionsMixin.js'
import { ProcessService, getServicesBasePath } from '@/services.js'
import { getDeepLinkEntries, resolveDeepLinkLabel, buildDeepLinkUrl, processDefinitionDeepLinkParams } from '@/utils/deepLinks.js'

/**
 * The actions of a process definition (CIB7-2120): suspend or activate, download the BPMN,
 * open it in the modeler, show the deployment and the configured deep links. The actions on its
 * instances are in ProcessDefinitionInstancesActionsGroup.
 *
 * Suspend and activate are confirmed and done here; `state-changed` then tells the parent, as
 * the instances changed their state too.
 *
 * Extension points, see ActionsGroup.vue for an action:
 * - a component that wraps this one (e.g. EE's ProcessDefinitionActionsGroupEE) adds actions after the
 *   CE ones with `extra-actions`, and puts what they need, such as their dialogs, into the default slot
 * - a component that extends this one overrides the computed `actions`, calling this one's for the CE
 *   actions. Every CE action is in the list, with `isVisible` telling whether it is offered, so the
 *   extension finds each by its key and can change it, its visibility included.
 *
 * On a small display (SmallDisplay) the pinned button shows only its icon.
 */
export default {
  name: 'ProcessDefinitionActionsGroup',
  extends: SmallDisplay,
  components: { ActionsGroup, ConfirmDialog, SuccessAlert },
  mixins: [permissionsMixin, navigationPermissionsMixin],
  inject: ['currentLanguage'],
  emits: ['state-changed'],
  props: {
    process: { type: Object, required: true },
    // Actions added after the CE ones, by a component that wraps this one
    extraActions: { type: Array, default: () => [] }
  },
  computed: {
    actions() {
      return [

        { key: 'suspend',
          title: this.$t('process.suspendProcess.title'),
          tooltip: this.$t('process.suspendProcess.tooltip'),
          icon: 'mdi-pause-circle-outline',
          group: 'state',
          isVisible: this.process.suspended === 'false',
          action: () => this.$refs.confirmSuspend.show(),
        },

        { key: 'activate',
          title: this.$t('process.activateProcess.title'),
          tooltip: this.$t('process.activateProcess.tooltip'),
          icon: 'mdi-play-circle-outline',
          group: 'state',
          isVisible: this.process.suspended !== 'false',
          action: () => this.$refs.confirmActivate.show(),
        },

        { key: 'downloadBpmn',
          title: this.$t('process.downloadBpmn.title'),
          tooltip: this.$t('process.downloadBpmn.tooltip'),
          icon: 'mdi-download',
          group: 'process',
          action: () => this.downloadBpmn(),
        },

        { key: 'openModeler',
          title: this.$t('process.openModeler.title'),
          tooltip: this.$t('process.openModeler.tooltip'),
          icon: 'mdi-pencil-outline',
          group: 'process',
          isVisible: !!this.permissionsModeler,
          action: { name: 'modeler', query: { processId: this.process.id, type: 'bpmn' } },
        },

        { key: 'showDeployment',
          title: this.$t('process.showDeployment.title'),
          tooltip: this.$t('process.showDeployment.tooltip'),
          icon: 'mdi-file-eye-outline',
          group: 'process',
          action: { path: '/seven/auth/deployments/' + this.process.deploymentId },
        },

        ...this.deepLinkActions,
        ...this.extraActions,
      ]
    },
    deepLinkParams() {
      return processDefinitionDeepLinkParams(this.process, this.currentLanguage())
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
    },
    // Suspends or activates the definition together with its instances
    async setSuspended(suspended) {
      // Read before the call: the prop may change while it runs
      const process = this.process
      await ProcessService.suspendProcess(process.id, suspended, true)
      this.$store.dispatch('setSuspended', { process, suspended: String(suspended) })
      this.$refs.success.show()
      this.$emit('state-changed', suspended)
    }
  }
}
</script>
