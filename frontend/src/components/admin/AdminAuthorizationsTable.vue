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
    <WarningBox v-if="authorizationDisabled" :message="$t('admin.authorizations.authorizationDisabledWarning')"/>
    <div class="container-fluid pb-2 pt-4">
      <h4>{{ $t('admin.authorizations.resourcesTypes.' + resourcesTypes[$route.params.resourceTypeId].key) }}</h4>
      <i18n-t :keypath="`admin.authorizations.resourcesTypesDescriptions.${resourcesTypes[$route.params.resourceTypeId].key}`"
        :key="resourcesTypes[$route.params.resourceTypeId].key" tag="div" scope="global" class="alert alert-info">
        <template #tasklist><strong>tasklist</strong></template>
        <template #cockpit><strong>cockpit</strong></template>
        <template #admin><strong>admin</strong></template>
        <template #userProfile><strong>userProfile</strong></template>
        <template #ins7ght><strong>ins7ght</strong></template>
        <template #modeler><strong>modeler</strong></template>
        <template #access><strong>Access</strong></template>
        <template #all><strong>All</strong></template>
        <template #bpmn><strong>BPMN</strong></template>
        <template #dmn><strong>DMN</strong></template>
        <template #create><strong>CREATE</strong></template>
        <template #createBatch><strong>CREATE_BATCH_*</strong></template>
        <template #systemSettings><strong>{{ $t('admin.authorizations.resourcesTypesDescriptionsTerms.systemSettings') }}</strong></template>
        <template #userOperationLog><strong>{{ $t('admin.authorizations.resourcesTypesDescriptionsTerms.userOperationLog') }}</strong></template>
        <template #br><br></template>
      </i18n-t>
      <div class="row align-items-center px-4">
        <div class="col-4">
          <SearchInput input-id="authorizations-search" size="sm" v-model.trim="filter"/>
        </div>
        <div class="col-8 text-end">
          <b-button class="me-1" size="sm" variant="secondary" @click="add()">
            <span class="mdi mdi-plus"> {{ $t('admin.authorizations.add') }} </span>
          </b-button>
          <b-button v-if="$root.config.userProvider === 'org.cibseven.webapp.auth.SevenUserProvider' && exportableAuth" size="sm" variant="light"
            :disabled="exporting" @click="exportCSV()">
            <span v-if="exporting"><b-spinner small></b-spinner> {{ $t('admin.exportCsv') }}</span>
            <span v-else class="mdi mdi-download"> {{ $t('admin.exportCsv') }} </span>
          </b-button>
        </div>
      </div>
    </div>
    <div class="container-fluid overflow-auto h-100 g-0" @scroll="showMore">
      <div class="px-4 mb-5">
        <FlowTable striped resizable thead-class="sticky-header light" :items="authorizations" primary-key="id"
          :native-layout="false"
          :fields="authorizationFields"
          class="shadow-sm border rounded"
        >
          <template v-slot:cell(type)="row">
            <div class="w-100 d-flex align-items-center" v-if="edit === row.item.id && edit === '0'">
              <span> {{ $t('admin.authorizations.types.' + types[row.item.type].key) }} </span>
              <b-dropdown class="float-right" size="lg" variant="link" toggle-class="text-decoration-none" no-caret>
                <template #button-content>
                  <b-button class="border-0" variant="outline-secondary">
                    <span class="mdi mdi-18px mdi-pencil"></span>
                  </b-button>
                </template>
                <b-dropdown-item class="ms-2" v-for="type in types" :key="type.key"
                  @click="setType(row.item, type.id)" :active="row.item.type === type.id">
                  {{ $t('admin.authorizations.types.' + type.key) }}
                </b-dropdown-item>
              </b-dropdown>
            </div>
            <div v-else>
              <span> {{ $t('admin.authorizations.types.' + types[row.item.type].key) }} </span>
            </div>
          </template>
        <!-- OLD ID COLUMN (ONLY LEFT DURING DEVELOPMENT FOR ORIENTATION PURPOSES)
          <template v-slot:cell(userIdGroupId)="row">
            <div v-if="edit === row.item.id">
              <b-input-group>
                <b-input-group-prepend>
                  <b-button variant="outline-secondary" :disabled="isGlobal(row.item)" @click="isUserToEdit = !isUserToEdit">
                    <span class="mdi" :class="isUserToEdit ? 'mdi-account' : 'mdi-account-group'"></span>
                  </b-button>
                </b-input-group-prepend>
                <label :for="'authz-identity-' + row.item.id" class="visually-hidden">{{ $t('admin.authorizations.userIdGroupId') }}</label>
                <b-form-input v-if="row.item.userId" :id="'authz-identity-' + row.item.id" v-model="row.item.userId" :disabled="isGlobal(row.item)"></b-form-input>
                <b-form-input v-else :id="'authz-identity-' + row.item.id" v-model="row.item.groupId"></b-form-input>
              </b-input-group>
            </div>
            <div v-else>
              <span class="mdi" :class="row.item.userId ? 'mdi-account' : 'mdi-account-group'"></span>
              {{ row.item.userId != null ? row.item.userId : row.item.groupId }}
            </div>
          </template>
        -->
          <template v-slot:cell(userIdGroupId)="row">
            <div v-if="edit === row.item.id">
              <b-input-group>
                <b-input-group-prepend>
                  <b-button variant="outline-secondary" :disabled="isGlobal(row.item)" @click="isUserToEdit = !isUserToEdit">
                    <span class="mdi" :class="isUserToEdit ? 'mdi-account' : 'mdi-account-group'"></span>
                  </b-button>
                </b-input-group-prepend>
                <label :for="'authz-identity-' + row.item.id" class="visually-hidden">{{ $t('admin.authorizations.userIdGroupId') }}</label>
                <b-form-input v-if="row.item.userId" :id="'authz-identity-' + row.item.id" v-model="row.item.userId" :disabled="isGlobal(row.item)"></b-form-input>
                <b-form-input v-else :id="'authz-identity-' + row.item.id" v-model="row.item.groupId"></b-form-input>
              </b-input-group>
            </div>
            <div v-else>
              <span class="mdi" :class="row.item.userId ? 'mdi-account' : 'mdi-account-group'"></span>
              {{ row.item.userId != null ? row.item.userId : row.item.groupId }}
            </div>
          </template>
          <template v-slot:cell(userNameGroupName)="row">
            <div v-if="edit === row.item.id">
              <b-input-group>
                <b-input-group-prepend>
                  <b-button variant="outline-secondary" :disabled="isGlobal(row.item)" @click="isUserToEdit = !isUserToEdit">
                    <span class="mdi" :class="isUserToEdit ? 'mdi-account' : 'mdi-account-group'"></span>
                  </b-button>
                </b-input-group-prepend>
                <label :for="'authz-identity-' + row.item.id" class="visually-hidden">{{ getIdentityName(row.item) || '-' }}</label>
                <b-form-input v-if="row.item.userId" :id="'authz-identity-' + row.item.id" v-model="row.item.userId" :disabled="isGlobal(row.item)"></b-form-input>
                <b-form-input v-else :id="'authz-identity-' + row.item.id" v-model="row.item.groupId"></b-form-input>
              </b-input-group>
            </div>
            <div v-else>
              <span class="mdi" :class="row.item.userId ? 'mdi-account' : 'mdi-account-group'"></span>
              {{ getIdentityName(row.item) || '-' }}
            </div>
          </template>
          <template v-slot:cell(permissions)="row">
            <div class="w-100 d-flex align-items-center" v-if="edit === row.item.id">
              <span v-if="selected.length === resourcesTypes[$route.params.resourceTypeId].permissions.length">
                ALL
              </span>
              <span v-else-if="selected.length === 0">
                NONE
              </span>
              <span v-else>{{ selected.join(", ") }}</span>
              <b-dropdown class="float-right" size="lg" variant="link" toggle-class="text-decoration-none" no-caret>
                <template #button-content>
                  <b-button class="border-0" variant="outline-secondary"><span class="mdi mdi-18px mdi-pencil"></span></b-button>
                </template>
                <b-form-checkbox class="ms-2" @input="selectAll(row.item)">
                  <span v-if="selected.length === resourcesTypes[$route.params.resourceTypeId].permissions.length">
                    {{ $t('admin.authorizations.unselectAll') }}
                  </span>
                  <span v-else>
                    {{ $t('admin.authorizations.selectAll') }}
                  </span>
                </b-form-checkbox>
                <b-dropdown-divider></b-dropdown-divider>
                <template v-for="permission in resourcesTypes[$route.params.resourceTypeId].permissions" :key="permission">
                  <b-dropdown-divider v-if="hasSeparatorBefore($route.params.resourceTypeId, permission)"></b-dropdown-divider>
                  <b-form-checkbox class="ms-2" :value="permission" v-model="selected">{{ permission }}</b-form-checkbox>
                </template>
              </b-dropdown>
            </div>
            <div v-else>
              <span v-if="row.item.permissions.length > 0">{{ row.item.permissions.join(", ") }}</span>
              <span v-if="row.item.permissions.length === 0">NONE</span>
            </div>
          </template>
          <template v-slot:cell(name)="row">
            <div v-if="edit === row.item.id">
              <label :for="'authz-name-' + row.item.id" class="visually-hidden">{{ $t('admin.authorizations.name') }}</label>
              <b-form-select :id="'authz-name-' + row.item.id" v-model="row.item.name" :options="filterNameOptions" @change="onFilterNameChange(row.item)">
                <template v-slot:first>
                  <b-form-select-option :value="null"></b-form-select-option>
                </template>
              </b-form-select>
            </div>
            <div v-else> {{ row.item.name }} </div>
          </template>
          <template v-slot:cell(resourceId)="row">
            <div v-if="edit === row.item.id">
              <label :for="'authz-resource-' + row.item.id" class="visually-hidden">{{ $t('admin.authorizations.resourceId') }}</label>
              <b-form-input :id="'authz-resource-' + row.item.id" v-model="row.item.resourceId" :readonly="!!row.item.name"></b-form-input>
            </div>
            <div v-else> {{ row.item.resourceId }} </div>
          </template>
          <template v-slot:cell(actions)="row">
            <template v-if="edit === row.item.id">
              <CellActionButton @click="save(row.item)" :disabled="row.item.userId == null && row.item.groupId == null" :title="$t('admin.authorizations.buttons.save')" icon="mdi-content-save-outline"></CellActionButton>
              <CellActionButton @click="cancelEdit(row.item)" :title="$t('admin.authorizations.buttons.cancel')" icon="mdi-block-helper"></CellActionButton>
            </template>
            <template v-else>
              <CellActionButton @click="prepareEdit(row.item)" :title="$t('admin.authorizations.buttons.edit')" icon="mdi-pencil-outline"></CellActionButton>
              <CellActionButton @click="prepareRemove(row.item)" :title="$t('admin.authorizations.buttons.delete')" icon="mdi-delete-outline"></CellActionButton>
            </template>
          </template>
        </FlowTable>
        <div class="text-center w-100" v-if="loading">
          <BWaitingBox class="d-inline me-2" styling="width: 35px"></BWaitingBox> {{ $t('admin.loading') }}
        </div>
        <div class="text-center w-100" v-if="!loading && authorizations.length === 0">
          {{ $t('admin.noResults') }}
        </div>
      </div>
    </div>

    <ConfirmDialog ref="deleteModal" @ok="remove(authorizationSelected)" :ok-title="$t('confirm.delete')">
      <span v-if="authorizationSelected">
        <i18n-t keypath="admin.authorizations.confirmDelete" tag="span" scope="global"/>
        <br><br>
        <template v-for="(value, key) in authTranslationMap" :key="key">
          <strong>
            <i18n-t :keypath="`admin.authorizations.confirmParams.${key}`" tag="span" scope="global"></i18n-t>
          </strong>
          <span>{{ value }}</span>
          <br>
        </template>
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
import WarningBox from '@/components/common-components/WarningBox.vue'
import SearchInput from '@/components/common-components/SearchInput.vue'
import usersMixin from '@/mixins/usersMixin.js'

// admin.types is deployment configuration and has carried its ids as strings, while the engine
// models the type as an int. Numbering them here keeps the type a number everywhere below.
function numberedTypes(types) {
  return Object.fromEntries(Object.entries(types).map(([key, type]) => [key, { ...type, id: Number(type.id) }]))
}

const TYPE_GLOBAL = 0
const TYPE_ALLOW = 1
// The engine's wildcard identity, meaning "every user".
const ALL_USERS = '*'

export default {
  name: 'AdminAuthorizationsTable',
  components: { FlowTable, TaskPopper, BWaitingBox, ConfirmDialog, CellActionButton, WarningBox, SearchInput },
  mixins: [usersMixin],
  data: function () {
    return {
      selected: [],
      filter: '',
      authorizations: [],
      resourcesTypes: this.$root.config.admin.resourcesTypes,
      types: numberedTypes(this.$root.config.admin.types),
      edit: null,
      editBackup: null,
      isUserToEdit: true,
      authorizationSelected: null,
      firstResult: 0,
      maxResults: 40,
      loading: false,
      exporting: false
    }
  },
  watch: {
    '$route.params.resourceTypeId': function(resourceTypeId) {
      this.authorizations = []
      this.firstResult = 0
      this.loading = true
      this.loadAuthorizations(resourceTypeId)
    },
    filter: function() {
      this.searchAuthorizations()
    }
  },
  mounted: function () {
    if (this.$route.params.resourceTypeId) {
      this.loading = true
      this.loadAuthorizations(this.$route.params.resourceTypeId)
    }
  },
  computed: {
    authorizationDisabled() {
      return !this.$root.config.authorizationEnabled
    },
    authorizationFields: function() {
      const hasNameField = this.$route.params.resourceTypeId === '5'

      const baseFields = [
        { label: 'admin.authorizations.type', key: 'type' },
        { label: 'admin.authorizations.userIdGroupId', key: 'userIdGroupId' },
        { label: 'admin.authorizations.userNameGroupName', key: 'userNameGroupName', sortable: false },
        { label: 'admin.authorizations.permissions', key: 'permissions' },
        { label: 'admin.authorizations.resourceId', key: 'resourceId' },
        { label: 'admin.authorizations.actions', key: 'actions', class: 'text-center', sortable: false,
          thClass: 'justify-content-center', tdClass: 'justify-content-center py-0' }
      ]
      if (hasNameField)
        baseFields.splice(4, 0, { label: 'admin.authorizations.name', key: 'name', class: 'col-2' })

      const colSizes = hasNameField ?
        ['col-1', 'col-2', 'col-3', 'col-2', 'col-2', 'col-1 text-center'] :
        ['col-1', 'col-2', 'col-3', 'col-2', 'col-3', 'col-1 text-center']
      baseFields.forEach((field, index) => {
        field.class = colSizes[index]
      })

      return baseFields
    },
    exportableAuth: function() {
      return ['0', '4', '5', '6', '9'].includes(this.$route.params.resourceTypeId)
    },
    filterNameOptions: function() {
      return this.$store.state.filter.list.map(item => item.name)
    },
    authTranslationMap() {
      return {
        type: this.$t('admin.authorizations.types.' + this.types[this.authorizationSelected.type].key),
        user: this.authorizationSelected.userId,
        group: this.authorizationSelected.groupId,
        permissions: this.authorizationSelected.permissions.join(', '),
        resource: this.$t('admin.authorizations.resourcesTypes.' + this.resourcesTypes[this.$route.params.resourceTypeId].key),
        resourceId: this.authorizationSelected.resourceId
      }
    }
  },
  methods: {
    resolveIdentityNames: function (authorizations) {
      this.$store.dispatch('addUsersByIds', authorizations.map(a => a.userId).filter(id => id !== ALL_USERS))
      this.$store.dispatch('addGroupsByIds', authorizations.map(a => a.groupId))
    },
    // Empty when there is no name, the ID is already shown in the column next to it.
    getIdentityName: function ({ userId, groupId }) {
      if (userId != null) {
        const name = this.getDisplayName(userId)
        //return name === userId ? '' : name
        return name
      }
      return this.$store.state.group.groupIdMap[groupId]?.name || ''
    },
    loadAuthorizations: debounce(800, function (resourceTypeId, showMore = false) {
      AdminService.findAuthorizations({
          resourceType: resourceTypeId,
          firstResult: this.firstResult,
          maxResults: this.maxResults
        }).then(response => {
          if (!showMore) this.authorizations = response
          else this.authorizations = this.authorizations.concat(response)

          this.authorizations.forEach(authorization => {
            authorization.userIdGroupId = authorization.userId != null ? authorization.userId : authorization.groupId
          })

          if (resourceTypeId === '5') {
            this.authorizations.forEach(authorization => {
              const filter = this.$store.state.filter.list.find(obj => obj.id === authorization.resourceId)
              if (filter) authorization.name = filter.name
            })
          }
          this.resolveIdentityNames(response)
          this.loading = false
        })
    }),
    prepareEdit: function (authorization) {
      // In case we press edit and we are in the middle to add a new authorization, that extra "unfinished"
      // auth needs to be removed from list.
      if (this.authorizations[0].id === "0") this.authorizations.shift()
      this.edit = authorization.id
      // The editor writes straight into the row, so keep its stored state to undo an abandoned edit.
      this.editBackup = { ...authorization, permissions: [...authorization.permissions] }
      // A GLOBAL authorization is always the user "*" without a group, keep the editor in line with that.
      if (this.isGlobal(authorization)) this.applyGlobalIdentity(authorization)
      this.isUserToEdit = (authorization.userId != null)
      if (authorization.permissions.length === 0) {
        this.selected = []
      }
      else if (authorization.permissions.length === 1 && authorization.permissions[0] === 'ALL') {
        this.selected = [...this.resourcesTypes[this.$route.params.resourceTypeId].permissions]
      }
      else if (authorization.permissions.length === 1 && authorization.permissions[0] === 'NONE') {
        this.selected = []
      }
      else {
        this.selected = [...authorization.permissions]
      }
      this.authorizationSelected = authorization
    },
    prepareRemove: function (authorization) {
      this.authorizationSelected = authorization
      this.$refs.deleteModal.show()
    },
    cancelEdit: function(authorization) {
      this.selected = []
      this.edit = null
      authorization = this.authorizationSelected
      this.authorizationSelected = null
      // If id == 0 then means that we are creating a new authorization.
      if (authorization.id === "0") {
        this.authorizations.shift()
      } else if (this.editBackup && this.editBackup.id === authorization.id) {
        // Nothing was persisted, so the table has to show the stored row again and not the abandoned input.
        Object.assign(authorization, this.editBackup)
      }
      this.editBackup = null
    },
    remove: function(authorization) {
      AdminService.deleteAuthorization(authorization.id).then(() => {
        this.authorizationSelected = null
        this.firstResult = 0
        this.loadAuthorizations(this.$route.params.resourceTypeId)
      })
    },
    selectAll: function() {
      if (this.selected.length === this.resourcesTypes[this.$route.params.resourceTypeId].permissions.length) {
        this.selected = []
      } else {
        this.selected = this.resourcesTypes[this.$route.params.resourceTypeId].permissions
      }
    },
    isGlobal: function (authorization) {
      return authorization.type === TYPE_GLOBAL
    },
    isAllow: function (authorization) {
      return authorization.type === TYPE_ALLOW
    },
    setType: function (authorization, typeId) {
      const wasGlobal = this.isGlobal(authorization)
      authorization.type = typeId
      if (this.isGlobal(authorization)) {
        this.applyGlobalIdentity(authorization)
      } else if (wasGlobal) {
        // Drop the identity that GLOBAL forced, so a real user or group can be entered.
        authorization.userId = null
        authorization.groupId = null
        authorization.userIdGroupId = null
        this.isUserToEdit = true
      }
    },
    applyGlobalIdentity: function (authorization) {
      // AuthorizationEntity.setUserId() rejects a GLOBAL authorization whose userId is not "*",
      // and a GLOBAL authorization never carries a groupId, so there is nothing to enter here.
      authorization.userId = ALL_USERS
      authorization.groupId = null
      authorization.userIdGroupId = ALL_USERS
      this.isUserToEdit = true
    },
    save: function (authorization) {
      if ((this.isUserToEdit) && (authorization.userId == null)) {
        authorization.userId = authorization.groupId
        authorization.groupId = null
      } else if ((!this.isUserToEdit) && (authorization.groupId == null)) {
        authorization.groupId = authorization.userId
        authorization.userId = null
      }
      authorization.userIdGroupId = authorization.userId != null ? authorization.userId : authorization.groupId

     //Global should be used instead of an ALLOW to set permissions for all users
      const convertedToGlobal = this.isAllow(authorization) && authorization.userId === ALL_USERS
      if (convertedToGlobal) {
        authorization.type = TYPE_GLOBAL
        authorization.groupId = null
      }

      if (this.selected.length === this.resourcesTypes[this.$route.params.resourceTypeId].permissions.length) {
        authorization.permissions = ['ALL']
      } else if (this.selected.length === 0) {
        authorization.permissions = ['NONE']
      } else {
        authorization.permissions = this.selected
      }
      if (this.isGlobal(authorization) && this.hasConflictingGlobal(authorization)) {
        // Show the row as it was entered again, the conversion never reached the engine.
        if (convertedToGlobal) authorization.type = TYPE_ALLOW
        this.$root.$refs.error.show({ type: 'globalAuthorizationExists', params: [authorization.resourceId] })
        return
      }

      this.resolveIdentityNames([authorization])
      return this.persistAuthorization(authorization, convertedToGlobal)
    },
    hasConflictingGlobal: function (authorization) {
      if (authorization.resourceId == null) return false
      // Checked against the rows at hand, so saving stays a single request. A conflict with a row that was
      // never loaded still ends up rejected by the engine, and reloadAfterRejectedSave() cleans that up.
      return this.authorizations.some(row => row !== authorization && this.isGlobal(row) &&
        row.resourceId === authorization.resourceId)
    },
    persistAuthorization: function (authorization, convertedToGlobal) {
      this.editBackup = null
      // If id == 0 then means that we are creating a new authorization. and new auth is going to be always in first place.
      if (authorization.id === "0") {
        authorization.id = null
        return AdminService.createAuthorization(authorization).then((res) => {
          authorization.id = res.id
        }, () => this.reloadAfterRejectedSave())
      } else if (convertedToGlobal) {
        // The engine keeps the type of an existing authorization: its update maps permissions, user, group
        // and resource, but never TYPE_, so a PUT would report success and leave the ALLOW row in place.
        // The row therefore has to be replaced. The new row is created first, so that a rejected create --
        // a GLOBAL row for this resource already exists, for instance -- leaves the old one untouched.
        const replacedId = authorization.id
        authorization.id = null
        return AdminService.createAuthorization(authorization).then((res) => {
          authorization.id = res.id
          return AdminService.deleteAuthorization(replacedId).then(() => {
            this.cancelEdit(authorization)
          })
        }, () => this.reloadAfterRejectedSave())
      } else {
        return AdminService.updateAuthorization(authorization.id, authorization).then(() => {
          this.cancelEdit(authorization)
        }, () => this.reloadAfterRejectedSave())
      }
    },
    reloadAfterRejectedSave: function () {
      // The engine refused the row, so the table must not keep showing it as if it had been saved.
      // The error itself is reported by the global axios error handler.
      this.edit = null
      this.selected = []
      this.authorizationSelected = null
      this.firstResult = 0
      this.loading = true
      this.loadAuthorizations(this.$route.params.resourceTypeId)
    },
    add: function () {
      // If we are already adding a new element, no more should be allowed.
      if (this.authorizations.length === 0 || this.authorizations[0].id !== "0") {
        this.authorizations.unshift({
          id: "0",
          type: TYPE_ALLOW,
          permissions: [...this.resourcesTypes[this.$route.params.resourceTypeId].permissions],
          userId: null,
          groupId: null,
          resourceType: this.$route.params.resourceTypeId,
          resourceId: null
        })
        this.selected = this.authorizations[0].permissions
        this.editBackup = null
        this.isUserToEdit = true
        this.authorizationSelected = this.authorizations[0]
        this.edit = this.authorizationSelected.id
      }
    },
    showMore: function(el) {
      if (this.firstResult <= this.authorizations.length && !this.loading) {
        if ((el.target.offsetHeight + el.target.scrollTop + 1) >= el.target.scrollHeight && this.filter==='') {
          this.firstResult += this.maxResults
          this.loading = true
          this.loadAuthorizations(this.$route.params.resourceTypeId, true)
        }
      }
    },
    searchAuthorizations: function() {
      if (this.filter.length > 2) {
        this.authorizations = []
        this.loading = true
        this.findAuthorizations(this.filter)
      } else if (!this.filter || this.filter.length === 0) {
        this.authorizations = []
        this.authorizationSelected = null
        this.firstResult = 0
        this.loading = true
        this.loadAuthorizations(this.$route.params.resourceTypeId)
      }
    },
    findAuthorizations: debounce(800, function(filter) {
      Promise.all([
        AdminService.findAuthorizations({ resourceType: this.$route.params.resourceTypeId, resourceId: filter }),
        AdminService.findAuthorizations({ resourceType: this.$route.params.resourceTypeId, userIdIn: filter }),
        AdminService.findAuthorizations({ resourceType: this.$route.params.resourceTypeId, groupIdIn: filter })
      ])
      .then(authorizations => {
        authorizations = authorizations[0].concat(authorizations[1]).concat(authorizations[2])
        // Remove duplicates
        authorizations = authorizations.filter((value, index, self) =>
          index === self.findIndex((t) => (
          t.id === value.id
          ))
        )
        this.authorizations = authorizations
        this.resolveIdentityNames(authorizations)
        this.loading = false
      })
    }),
    onFilterNameChange: function(item) {
      const filter = this.$store.state.filter.list.find(obj => obj.name === item.name)
      if (filter) item.resourceId = filter.id
      else item.resourceId = '*'
    },
    hasSeparatorBefore: function(resourceTypeId, permission) {
      switch (resourceTypeId) {
        case '6': // processDefinition
          return ['SUSPEND', 'READ_TASK'].includes(permission)
        case '7': // task
          return ['TASK_ASSIGN', 'UPDATE_VARIABLE'].includes(permission)
        case '8': // processInstance
          return ['RETRY_JOB'].includes(permission)
        case '10': // decisionDefinition
          return ['CREATE_INSTANCE', 'READ_HISTORY'].includes(permission)
        case '13': // batch
          return ['READ_HISTORY', 'CREATE_BATCH_MIGRATE_PROCESS_INSTANCES'].includes(permission)
        default:
          return false
      }
    },
    exportCSV: function() {
      this.exporting = true
      const params = this.$route.params
      const keys = ['type', 'userIdGroupId', 'permissions', 'resourceId']
      let csvContent = keys.map(k => this.$t('admin.authorizations.' + k)).join(';') + '\n'
      AdminService.findAuthorizations({ resourceType: params.resourceTypeId }).then(auths => {
        if (auths.length > 0) {
          auths.forEach(r => {
            csvContent += getStringObjByKeys(keys, r) + '\n'
          })
          const csvBlob = new Blob([csvContent], { type: 'text/csv' })
          const filename = 'authorizations_' + this.$t('admin.authorizations.resourcesTypes.' + params.resourceTypeKey) +
            '_' + moment().format('YYYYMMDD_HHmm') + '.csv'
          this.$refs.importPopper.triggerDownload(csvBlob, filename)
        }
        this.exporting = false
      })
    }
  }
}
</script>
