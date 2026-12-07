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
    <ActionsGroup :actions="actions" :pinned-buttons="0" :inline-text="true" :tooltip="$t('actionsGroup.tooltip.process-instance')" />
    <component :is="ProcessInstanceActionsPlugin" v-if="ProcessInstanceActionsPlugin" :instance="instance" :process="process"
      @actions="pluginActions = $event"></component>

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
 * instance, delete the history of an ended one, the configured deep links and the actions of an
 * optional `ProcessInstanceActionsPlugin`.
 *
 * Each action is confirmed and done here; the parent is told what changed:
 * - `state-changed` with the new state, after suspend or activate
 * - `instance-stopped`, after the runtime instance was deleted; its history stays
 * - `instance-deleted`, after its history was deleted; the group then opens the instances of
 *   the definition, as the instance is gone
 *
 * Extension point: a `ProcessInstanceActionsPlugin` component added to this component (e.g. by
 * the EE overlay) is rendered with the props `instance` and `process` and emits `actions` with a
 * list of ActionsGroup actions, see ActionsGroup.vue. It renders no buttons of its own, only
 * what its actions need, such as dialogs.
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
  },
  data() {
    return {
      pluginActions: []
    }
  },
  computed: {
    ProcessInstanceActionsPlugin() {
      return this.$options.components?.ProcessInstanceActionsPlugin ?? null
    },
    // A history instance has a state; a runtime one only tells whether it is suspended or ended
    state() {
      if (this.instance.state) return this.instance.state
      if (this.instance.ended) return 'COMPLETED'
      return this.instance.suspended ? 'SUSPENDED' : 'ACTIVE'
    },
    isRunning() {
      return ['ACTIVE', 'SUSPENDED'].includes(this.state)
    },
    actions() {
      return [
        this.stateAction,
        { key: 'stopInstance',
          title: this.$t('process.stopInstance'),
          icon: 'mdi-stop-circle-outline',
          group: 'instance',
          isVisible: () => this.isRunning && this.canDeleteRuntimeProcessInstance(this.instance.id, this.process.key),
          action: () => this.confirm(this.stopInstance, 'process-instance.confirm.stopInstance'),
        },
        { key: 'deleteHistoryInstance',
          title: this.$t('process.deleteHistoryInstance'),
          icon: 'mdi-delete-outline',
          group: 'instance',
          isVisible: () => ENDED_STATES.includes(this.state) && this.canDeleteHistoryProcessInstance(this.process),
          action: () => this.confirm(this.deleteHistory, 'process-instance.confirm.deleteHistoryInstance', 'confirm.delete'),
        },
        ...this.pluginActions.map(action => ({ group: 'plugin', ...action })),
        ...this.deepLinkActions
      ]
    },
    stateAction() {
      const canSuspend = () => this.canSuspendProcessInstance(this.instance.id, this.process.key)
      return this.state === 'SUSPENDED'
        ? { key: 'activateInstance', title: this.$t('process.activateInstance'), icon: 'mdi-play-circle-outline',
          group: 'instance', isVisible: canSuspend,
          action: () => this.confirm(() => this.setSuspended(false), 'process-instance.confirm.activate',
            'process-instance.jobDefinitions.activate') }
        : { key: 'suspendInstance', title: this.$t('process.suspendInstance'), icon: 'mdi-pause-circle-outline',
          group: 'instance', isVisible: () => this.state === 'ACTIVE' && canSuspend(),
          action: () => this.confirm(() => this.setSuspended(true), 'process-instance.confirm.suspend',
            'process-instance.jobDefinitions.suspend') }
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
      return HistoryService.deleteProcessInstanceFromHistory(this.instance.id).then(() => {
        this.$emit('instance-deleted')
        this.$router.push({
          path: `/seven/auth/process/${process.key}/${process.version}`,
          query: { ...(process.tenantId ? { tenantId: process.tenantId } : {}), tab: 'instances' }
        })
      })
    }
  }
}
</script>
