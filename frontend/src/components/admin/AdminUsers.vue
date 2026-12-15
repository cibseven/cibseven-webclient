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
  <div class="d-flex flex-column bg-light" :style="{ height: 'calc(100% - 55px)' }">
    <div class="container pt-4">
      <div class="row align-items-center pb-2">
        <div class="col-4">
          <SearchInput input-id="admin-users-search" size="sm" v-model.trim="filter"/>
        </div>
        <div class="col-8 text-end">
          <b-button class="me-1" size="sm" variant="secondary" v-if="$root.config.userEditable" @click="add()">
            <span class="mdi mdi-plus"> {{ $t('admin.users.add') }} </span>
          </b-button>
          <b-button v-if="$root.config.userEditable" size="sm" variant="light"
            :disabled="exporting" @click="exportCSV()">
            <span v-if="exporting"><b-spinner small></b-spinner> {{ $t('admin.exportCsv') }}</span>
            <span v-else class="mdi mdi-download"> {{ $t('admin.exportCsv') }} </span>
          </b-button>
        </div>
      </div>
    </div>
    <div class="container overflow-auto bg-white shadow-sm border rounded g-0" @scroll="showMore">
      <FlowTable striped thead-class="sticky-header" :items="users" primary-key="id"
        :fields="tableFields">
        <template v-slot:cell(actions)="row">
          <template v-if="$root.config.userEditable">
            <CellActionButton @click="openUser(row.item)" :title="$t('admin.users.editUser')" icon="mdi-pencil-outline"></CellActionButton>
            <CellActionButton @click="prepareRemove(row.item)" :title="$t('admin.users.deleteUser')" icon="mdi-delete-outline"></CellActionButton>
          </template>
          <template v-else>
            <CellActionButton @click="openUser(row.item)" :title="$t('admin.users.viewUser')" icon="mdi-eye-outline"></CellActionButton>
          </template>
        </template>
      </FlowTable>
      <div class="mb-3 text-center w-100" v-if="loading">
        <BWaitingBox class="d-inline me-2" styling="width: 35px"></BWaitingBox> {{ $t('admin.loading') }}
      </div>
      <div class="mb-3 text-center w-100" v-if="!loading && users.length === 0">
        {{ $t('admin.noResults') }}
      </div>
    </div>

    <ConfirmDialog ref="deleteModal" @ok="remove(userSelected)" :ok-title="$t('confirm.delete')">
      <span v-if="userSelected">
        <p>{{ $t('admin.users.confirmDelete') }}</p>
        <p>
          <strong>{{ $t('admin.users.id') }}:</strong> {{ userSelected.id }} <br>
          <strong>{{ $t('admin.users.firstName') }}:</strong> {{ userSelected.firstName }}<br>
          <strong>{{ $t('admin.users.lastName') }}:</strong> {{ userSelected.lastName }}<br>
          <strong>{{ $t('admin.users.email') }}:</strong> {{ userSelected.email }}
        </p>
      </span>
    </ConfirmDialog>

    <TaskPopper ref="importPopper"></TaskPopper>
  </div>
</template>

<script>
import { AdminService } from '@/services.js'
import { moment } from '@/globals.js'
import { debounce } from '@/utils/debounce.js'
import { getStringObjByKeys } from '@/components/admin/utils.js'
import { FlowTable, TaskPopper, ConfirmDialog, BWaitingBox } from '@cib/common-frontend'
import CellActionButton from '@/components/common-components/CellActionButton.vue'
import SearchInput from '@/components/common-components/SearchInput.vue'

export default {
  name: 'AdminUsers',
  components: { FlowTable, TaskPopper, BWaitingBox, ConfirmDialog, CellActionButton, SearchInput },
  data: function () {
    return {
      selected: null,
      filter: '',
      users: [],
      userSelected: null,
      firstResult: 0,
      maxResults: 40,
      loading: false,
      exporting: false
    }
  },
  computed: {
    tableFields() {
      return [
        { label: 'admin.users.id', key: 'id', class: 'col-md-2 col-sm-2', tdClass: 'py-1' },
        { label: 'admin.users.firstName', key: 'firstName', class: 'col-md-3 col-sm-3', tdClass: 'py-1' },
        { label: 'admin.users.lastName', key: 'lastName', class: 'col-md-2 col-sm-2', tdClass: 'py-1' },
        { label: 'admin.users.email', key: 'email', class: 'col-md-3 col-sm-3', tdClass: 'py-1' },
        { label: 'admin.users.actions', key: 'actions', class: 'col-md-2 col-sm-2 text-center', sortable: false, thClass: 'justify-content-center', tdClass: 'justify-content-center py-0' }
      ]
    }
  },
  watch: {
    filter: function() {
      this.searchUsers()
    }
  },
  created: function() {
    this.loading = true
    this.loadUsers()
  },
  methods: {
    loadUsers: debounce(800, async function (showMore = false) {
      let users = null
      try {
        users = await AdminService.findUsers({ firstResult: this.firstResult, maxResults: this.maxResults })
      } catch {
        // Most failures are not reported by the global axios error handler; keep the current list
      }
      // A search started meanwhile owns the list now
      if (this.filter.length > 2) return
      if (users) this.users = showMore ? this.users.concat(users) : users
      this.loading = false
    }),
    add: function () {
      this.$router.push({ name: 'createUser' })
    },
    prepareRemove: function (user) {
      this.userSelected = user
      this.$refs.deleteModal.show()
    },
    remove: async function (user) {
      await AdminService.deleteUser(user.id)
      this.userSelected = null
      if (this.filter.length > 2) {
        // Search results: reloading the full list would be ignored, so drop the deleted user directly
        this.users = this.users.filter(u => u.id !== user.id)
        return
      }
      this.firstResult = 0
      this.loadUsers()
    },
    openUser: function (user) {
      this.$router.push({ name: 'adminUserProfile', params: { userId: user.id } })
    },
    showMore: function(el) {
      if (this.firstResult <= this.users.length && !this.loading) {
        if ((el.target.offsetHeight + el.target.scrollTop + 1) >= el.target.scrollHeight && this.filter==='') {
          this.firstResult += this.maxResults
          this.loading = true
          this.loadUsers(true)
        }
      }
    },
    searchUsers: function() {
      if (this.filter.length > 2) {
        this.users = []
        this.loading = true
        this.findUsers(this.filter)
      } else if (!this.filter || this.filter.length === 0) {
        this.users = []
        this.userSelected = null
        this.firstResult = 0
        this.loading = true
        this.loadUsers()
      }
    },
    findUsers: debounce(800, async function(filter) {
      const firstNameLike = { firstNameLike: `*${filter}*`, likePatternIgnoreCase: true }
      const lastNameLike = { lastNameLike: `*${filter}*`, likePatternIgnoreCase: true }
      const id = { id: filter }
      // A failed request (e.g. the exact id lookup for a filter the server rejects) must not discard
      // the matches of the other two
      const results = await Promise.allSettled([AdminService.findUsers(firstNameLike),
        AdminService.findUsers(lastNameLike), AdminService.findUsers(id)])
      const found = results.filter(result => result.status === 'fulfilled').flatMap(result => result.value ?? [])
      if (filter !== this.filter) {
        // The user changed the filter meanwhile. A filter of 1-2 characters starts no new search and
        // the list was emptied for this one, so show the full list again.
        if (this.filter.length > 0 && this.filter.length <= 2) {
          this.firstResult = 0
          this.loadUsers()
        }
        return
      }
      // Remove duplicates
      this.users = [...new Map(found.map(user => [user.id, user])).values()]
      this.loading = false
    }),
    exportCSV: function() {
      this.exporting = true
      const keys = ['id', 'firstName', 'lastName', 'email']
      let csvContent = keys.map(k => this.$t('admin.users.' + k)).join(';') + '\n'
      AdminService.findUsers().then(users => {
        if (users.length > 0) {
          users.forEach(r => {
            csvContent += getStringObjByKeys(keys, r) + '\n'
          })
          const csvBlob = new Blob([csvContent], { type: 'text/csv' })
          const filename = 'users_' + moment().format('YYYYMMDD_HHmm') + '.csv'
          this.$refs.importPopper.triggerDownload(csvBlob, filename)
        }
        this.exporting = false
      })
    }
  }
}
</script>
