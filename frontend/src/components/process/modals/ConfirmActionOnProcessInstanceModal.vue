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
  <ConfirmDialog v-if="params" ref="confirm"
    @ok="params.ok(params.instance)" @hidden="onHidden"
    :ok-title="params?.okTitle">

    <p>{{ params?.message }}</p>
    <p>
      {{ $t('process.id') }}:
      <strong>{{ params?.instance?.id }}</strong>

      <br>{{ $t('process.startTime') }}:
      <strong :title="formatDateForTooltips(params?.instance?.startTime)">{{ formatDate(params?.instance?.startTime) }}</strong>

      <br>{{ $t('process.state') }}:
      <strong>{{ params?.instance?.state }}</strong>
    </p>

  </ConfirmDialog>
</template>

<script>
import { Modal } from 'bootstrap'
import { ConfirmDialog } from '@cib/common-frontend'
import { formatDate, formatDateForTooltips } from '@/utils/dates.js'

/**
 * Asks to confirm an action on a process instance. The dialog is rendered only while it is shown:
 * every row of an instances table has one (ProcessInstanceActionsGroup), and BModal moves its
 * element to <body> and never takes it back, so a dialog per row would stay there for good.
 */
export default {
  name: 'ConfirmActionOnProcessInstanceModal',
  components: { ConfirmDialog },
  data: function() {
    return {
      params: null
    }
  },
  methods: {
    formatDate,
    formatDateForTooltips,
    async show(params) {
      this.params = params
      await this.$nextTick()
      this.$refs.confirm.show()
    },
    // Closed: Vue removes the element from <body> with the dialog, Bootstrap's Modal is disposed here
    onHidden() {
      disposeModal(this.$refs.confirm?.$el)
      this.params = null
    }
  },
  // Unmounted with its parent, e.g. its row after the action reloaded the table: Vue removes the
  // element of the parent, but the dialog's element sits in <body>, so it is removed here. An open or
  // closing dialog (display block) is closed first: removed before that, the page would not scroll.
  beforeUnmount() {
    const element = this.$refs.confirm?.$el
    if (!element?.isConnected) return
    const remove = () => {
      disposeModal(element)
      element.remove()
    }
    const modal = Modal.getInstance(element)
    if (!modal || element.style.display !== 'block') return remove()
    element.addEventListener('hidden.bs.modal', remove, { once: true })
    modal.hide()
  }
}

function disposeModal(element) {
  if (element) Modal.getInstance(element)?.dispose()
}
</script>
