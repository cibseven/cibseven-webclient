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
    <ActionsGroup :actions="actions" v-bind="actionsGroupOptions" :tooltip="$t('actionsGroup.tooltip.process-instance')" />

    <ConfirmActionOnProcessInstanceModal ref="confirm"></ConfirmActionOnProcessInstanceModal>
    <SuccessAlert top="0" style="z-index: 1031" ref="success"> {{ $t('alert.successOperation') }}</SuccessAlert>
  </div>
</template>

<script>
import { SuccessAlert } from '@cib/common-frontend'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'
import ConfirmActionOnProcessInstanceModal from '@/components/process/modals/ConfirmActionOnProcessInstanceModal.vue'
import { permissionsMixin } from '@/permissions.js'
import { ProcessService, HistoryService } from '@/services.js'
import { getDeepLinkEntries, resolveDeepLinkLabel, buildDeepLinkUrl, processInstanceDeepLinkParams } from '@/utils/deepLinks.js'

const ENDED_STATES = ['COMPLETED', 'EXTERNALLY_TERMINATED', 'INTERNALLY_TERMINATED']

/**
 * The actions of a process instance (CIB7-2120): suspend or activate and stop a running
 * instance, delete the history of an ended one and the configured deep links.
 *
 * It is used in the header of the instance page, and with `has-view-action` in the rows of
 * InstancesTable: there it leads with "View", which opens the instance, and shows "View", the
 * state action and the end action as icon buttons, as the rows did before; the deep links go
 * into a three-dots menu. With `small-display`, all actions of a row go into that menu, and the
 * first action in the header shows only its icon.
 *
 * Each action is confirmed and done here; the parent is told what changed:
 * - `state-changed` with the new state, after suspend or activate
 * - `instance-stopped`, after the runtime instance was deleted; its history stays
 * - `instance-deleted`, after its history was deleted; when the page of the instance is open,
 *   the group then opens the instances of the definition, as the instance is gone
 *
 * Extension points for a component that extends this one (e.g. EE's ProcessInstanceActionsGroupEE):
 * - the computed `actions`, calling this one's for the CE actions, see ActionsGroup.vue
 * - the computed `is<Action>Visible` (suspend, activate, stop, delete history): when an action is offered
 * - the computed `actionsGroupOptions`: how ActionsGroup shows them
 */
export default {
  name: 'ProcessInstanceActionsGroup',
  components: { ActionsGroup, ConfirmActionOnProcessInstanceModal, SuccessAlert },
  mixins: [permissionsMixin],
  inject: ['currentLanguage'],
  emits: ['state-changed', 'instance-stopped', 'instance-deleted'],
  props: {
    // A history or a runtime process instance
    instance: { type: Object, required: true },
    // Its process definition
    process: { type: Object, required: true },
    // Lead with a "View" action that opens the instance, for a list of instances
    hasViewAction: { type: Boolean, default: false },
    // Whether the display is small, affecting how actions are shown
    smallDisplay: { type: Boolean, default: false }
  },
  computed: {
    // A history instance has a state; a runtime one only tells whether it is suspended or ended
    state() {
      if (this.instance.state) return this.instance.state
      if (this.instance.ended) return 'COMPLETED'
      return this.instance.suspended ? 'SUSPENDED' : 'ACTIVE'
    },
    isRunning() {
      return ['ACTIVE', 'SUSPENDED'].includes(this.state)
    },
    // The props of ActionsGroup that set how the actions are shown: in a list, "View", the state
    // and the end action are icon buttons; in the header, the first action is a button with text.
    // On a small display, a list shows only the three-dots menu, and the header only the icon.
    actionsGroupOptions() {
      return this.hasViewAction
        ? { pinnedButtons: this.smallDisplay ? 0 : 3, inlineText: false, toggleSize: 'sm' }
        : { pinnedButtons: 1, inlineText: !this.smallDisplay }
    },
    // Suspend or activate, then stop or delete the history: the state of the instance shows one of
    // each pair at most, as in the rows of the instances table before (CIB7-2120)
    actions() {
      return [
        ...(this.hasViewAction ? [this.viewAction] : []),
        ...(this.isSuspendVisible ? [this.suspendAction] : []),
        ...(this.isActivateVisible ? [this.activateAction] : []),
        ...(this.isStopVisible ? [this.stopAction] : []),
        ...(this.isDeleteHistoryVisible ? [this.deleteHistoryAction] : []),
        ...this.deepLinkActions
      ]
    },

    isSuspendVisible() {
      return this.state === 'ACTIVE' && this.canSuspendProcessInstance(this.instance.id, this.process.key)
    },
    isActivateVisible() {
      return this.state === 'SUSPENDED' && this.canSuspendProcessInstance(this.instance.id, this.process.key)
    },
    isStopVisible() {
      return this.isRunning && this.canDeleteRuntimeProcessInstance(this.instance.id, this.process.key)
    },
    isDeleteHistoryVisible() {
      return ENDED_STATES.includes(this.state) && this.canDeleteHistoryProcessInstance(this.process)
    },

    viewAction() {
      return {
        key: 'showInstance',
        title: this.$t('process.showInstance'),
        icon: 'mdi-eye-outline',
        group: 'view',
        action: {
          name: 'process',
          params: { processKey: this.process.key, versionIndex: this.process.version, instanceId: this.instance.id },
          query: {
            ...this.$route.query,
            ...(this.instance.tenantId ? { tenantId: this.instance.tenantId } : {}),
            tab: 'variables'
          }
        }
      }
    },
    suspendAction() {
      return {
        key: 'suspendInstance',
        title: this.$t('process.suspendInstance'),
        icon: 'mdi-pause-circle-outline',
        group: 'instance',
        action: () => this.confirm(() => this.setSuspended(true), 'process-instance.confirm.suspend',
          'process-instance.jobDefinitions.suspend')
      }
    },
    activateAction() {
      return {
        key: 'activateInstance',
        title: this.$t('process.activateInstance'),
        icon: 'mdi-play-circle-outline',
        group: 'instance',
        action: () => this.confirm(() => this.setSuspended(false), 'process-instance.confirm.activate',
          'process-instance.jobDefinitions.activate')
      }
    },
    stopAction() {
      return {
        key: 'stopInstance',
        title: this.$t('process.stopInstance'),
        icon: 'mdi-stop-circle-outline',
        group: 'instance',
        action: () => this.confirm(this.stopInstance, 'process-instance.confirm.stopInstance')
      }
    },
    deleteHistoryAction() {
      return {
        key: 'deleteHistoryInstance',
        title: this.$t('process.deleteHistoryInstance'),
        icon: 'mdi-delete-outline',
        group: 'instance',
        action: () => this.confirm(this.deleteHistory, 'process-instance.confirm.deleteHistoryInstance', 'confirm.delete')
      }
    },
    deepLinkParams() {
      return processInstanceDeepLinkParams(this.instance, this.process, this.currentLanguage())
    },
    deepLinkActions() {
      return getDeepLinkEntries(this.$root.config, 'processInstance')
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
    confirm(ok, message, okTitle) {
      this.$refs.confirm.show({
        ok,
        instance: this.instance,
        message: this.$t(message),
        okTitle: okTitle ? this.$t(okTitle) : undefined
      })
    },
    setSuspended(suspended) {
      return ProcessService.suspendInstance(this.instance.id, suspended).then(() => {
        this.$refs.success.show()
        this.$emit('state-changed', suspended ? 'SUSPENDED' : 'ACTIVE')
      })
    },
    stopInstance() {
      return ProcessService.stopInstance(this.instance.id).then(() => {
        this.$refs.success.show()
        this.$emit('instance-stopped')
      })
    },
    deleteHistory() {
      const process = this.process
      const instanceId = this.instance.id
      return HistoryService.deleteProcessInstanceFromHistory(this.instance.id).then(() => {
        this.$emit('instance-deleted')
        // The instance is gone, so its page cannot stay open: the instances of its definition are
        // opened. A list of instances stays, and loads them again.
        if (this.$route.params.instanceId !== instanceId) return
        this.$router.push({
          path: `/seven/auth/process/${process.key}/${process.version}`,
          query: { ...(process.tenantId ? { tenantId: process.tenantId } : {}), tab: 'instances' }
        })
      })
    }
  }
}
</script>
