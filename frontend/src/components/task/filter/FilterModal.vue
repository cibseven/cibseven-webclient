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
  <b-modal size="lg" scrollable ref="filterHandler" :title="$t(dialogTitle)">
    <div class="row">
      <div class="col-md-8">
        <b-form-group label-size="sm" :label-cols="4" :label="$t('nav-bar.filters.filterNameLabel')" :invalid-feedback="$t('nav-bar.filters.filterExists')">
          <label for="filter-name" class="visually-hidden">{{ $t('nav-bar.filters.filterNameLabel') }}</label>
          <b-form-input id="filter-name" size="sm" v-model="selectedFilterName" :placeholder="$t('nav-bar.filters.filterNamePlaceholder')" :state="isNameInvalid ? false : null"></b-form-input>
        </b-form-group>
      </div>
      <div class="col-md-4">
        <b-form-group label-size="sm" :label-cols="6" :label="$t('nav-bar.filters.filterPriorityLabel')">
          <label for="filter-priority" class="visually-hidden">{{ $t('nav-bar.filters.filterPriorityLabel') }}</label>
          <b-form-input id="filter-priority" size="sm" v-model="selectedFilterPriority"></b-form-input>
        </b-form-group>
      </div>
    </div>
    <hr class="my-0">
    <b-form-group :label-cols="12" label-class="mb-3" label-size="sm" :label="$t('nav-bar.filters.selectedCriteria')">
      <div class="container">
        <div class="row text-center px-3">
          <label class="visually-hidden" for="criteria-select">{{ $t('nav-bar.filters.selectProperty') }}</label>
          <b-form-select id="criteria-select" style="background-image: none" class="col-4" size="sm" @change="selectCriteria($event)" v-model="selectedCriteriaKey" :options="criteriasGrouped">
            <template v-slot:first>
              <b-form-select-option :value="null" disabled>-- {{ $t('nav-bar.filters.selectProperty') }} --</b-form-select-option>
            </template>
          </b-form-select>
          <div v-if="selectedCriteriaType !== 'variable'" class="col-5 pe-0">
            <FilterableSelect v-if="$store.state.user.searchUsers.length > 1 && selectedCriteriaType === 'filterable'" class="w-100" :placeholder="$t('nav-bar.filters.insertValue')"
            v-model="selectedCriteriaValue" :elements="$store.state.user.searchUsers" noInvalidValues/>
            <template v-else>
              <label class="visually-hidden" for="filterable-select">{{ $t('nav-bar.filters.insertValue') }}</label>
              <b-form-input id="filterable-select" size="sm" :placeholder="$t('nav-bar.filters.insertValue')" v-model="selectedCriteriaValue" :state="invalidDateValue ? false : null"></b-form-input>
            </template>
          </div>
          <div class="col-3 p-0">
            <b-button v-if="!isEditing" :disabled="!selectedCriteriaKey" @click="addCriteria" size="sm" class="mdi mdi-plus" variant="secondary">{{ $t('nav-bar.filters.addCriteria') }}</b-button>
            <div v-else class="d-flex justify-content-center">
              <CellActionButton @click="updateCriteria()" icon="mdi-content-save-outline" :title="$t('commons.save')"></CellActionButton>
              <CellActionButton @click="cancelEditCriteria()" icon="mdi-block-helper" :title="$t('confirm.cancel')"></CellActionButton>
            </div>
          </div>
        </div>
        <div v-if="invalidDateValue" class="row mt-2" role="alert"><small class="col-12 text-danger">{{ $t('nav-bar.filters.invalidDate', dateExamples()) }}</small></div>
        <div class="row mt-2"><small class="col-12" style="color: var(--gray)" v-html="$t('nav-bar.filters.legendExpression')"></small></div>
        <div class="row"><small class="col-12" style="color: var(--gray)">{{ $t('nav-bar.filters.legendMultiple') }}</small></div>
        <div v-if="selectedCriteriaType === 'variable'" class="mt-4">
          <div v-for="(criteria, index) of selectedCriteriaVariable" class="col-12 input-group px-0 pb-2 d-flex align-items-center" :key="index">
            <label :for="'filter-variable-key-' + index" class="visually-hidden">{{ $t('nav-bar.filters.insertVariableKey') }}</label>
            <b-form-input :id="'filter-variable-key-' + index" class="rounded me-2" size="sm" :placeholder="$t('nav-bar.filters.insertVariableKey')" v-model="criteria.name"></b-form-input>
            <label :for="'filter-variable-operator-' + index" class="visually-hidden">{{ $t('commons.operator') }}</label>
            <b-form-select :id="'filter-variable-operator-' + index" class="rounded me-2 mb-0" :options="variableOperators" size="sm" v-model="criteria.operator"></b-form-select>
            <label :for="'filter-variable-value-' + index" class="visually-hidden">{{ $t('nav-bar.filters.insertValue') }}</label>
            <b-form-input :id="'filter-variable-value-' + index" class="rounded me-2" size="sm" :placeholder="$t('nav-bar.filters.insertValue')" v-model="criteria.value"></b-form-input>
            <span>
              <b-button :class="index > 0 ? '': 'invisible'" size="sm"  variant="outline-secondary" class="mdi mdi-18px mdi-delete-outline border-0" @click="deleteProcessVariable(index)" :title="$t('confirm.delete')"></b-button>
            </span>
          </div>
          <b-button size="sm" variant="outline-secondary" class="mdi mdi-18px mdi-plus-circle-outline border-0" @click="addProcessVariable()"></b-button>
        </div>
      </div>
    </b-form-group>

    <div class="container-fluid border">
      <FlowTable :selectable="false" striped :items="criteriasToAdd"
        :fields="[
          { label: 'nav-bar.filters.criteria.key', key: 'name', class: 'col-5'},
          { label: 'nav-bar.filters.criteria.value', key: 'value', class: 'col-5'},
          { label: 'process.actions', key: 'actions', class: 'col-2', sortable: false, tdClass: 'py-0'},
        ]">

        <template v-slot:header(actions)>
            <!-- hide 'actions' header for better UI but keep it accessible for screen readers -->
          <span class="visually-hidden">{{ $t('process.actions') }}</span>
        </template>

        <template v-slot:cell(value)="row">
          <div v-if="row.item.key === 'processVariables'" class="w-100 overflow-hidden">
            <div v-for="(item, index) of row.item.value" class="d-flex gap-1" :key="index">
              <span :title="item.name" class="text-truncate flex-shrink-0" style="max-width: 50%">{{ item.name }}</span>
              <span class="flex-shrink-0">{{ getOperatorLabel(item.operator) }}</span>
              <span :title="item.value" class="text-truncate">{{ item.value }}</span>
            </div>
          </div>
          <span v-else> {{ formatCriteria(row.item.value) }} </span>
        </template>
        <template v-slot:cell(actions)="row">
          <CellActionButton icon="mdi-pencil" @click="editCriteria(row.index)" :title="$t('commons.edit')"></CellActionButton>
          <CellActionButton icon="mdi-delete-outline" @click="deleteCriteria(row.index)" :title="$t('confirm.delete')"></CellActionButton>
        </template>
      </FlowTable>
      <div v-if="criteriasToAdd.length < 1">
        <img src="@/assets/images/task/no_tasks_pending.svg" class="d-block mx-auto mb-3" style="width: 200px" alt="">
        <div class="h5 text-secondary text-center">{{ $t('nav-bar.filters.noCriterias') }}</div>
        <hr>
      </div>
      <b-form-checkbox v-if="existCandidateSelected" class="mb-3" v-model="includeAssigned" switch>
        <span>{{ $t('nav-bar.filters.includeAssigned') }}</span>
      </b-form-checkbox>
      <b-form-checkbox class="mb-3" v-model="matchAllCriteria" name="check-button" switch>
        <span>{{ $t('nav-bar.filters.matchAllCriteria') }}</span>
      </b-form-checkbox>
    </div>

    <hr class="my-0 mt-3">
    <div>
      <div class="d-flex align-items-center py-2 px-1" role="button" tabindex="0" style="cursor: pointer"
        @click="variablesExpanded = !variablesExpanded"
        @keydown.enter.prevent="variablesExpanded = !variablesExpanded"
        @keydown.space.prevent="variablesExpanded = !variablesExpanded">
        <span class="col-form-label col-form-label-sm fw-bold me-2">{{ $t('nav-bar.filters.variablesTitle') }}</span>
        <b-badge v-if="filterVariables.length > 0" class="text-bg-light rounded-pill me-2">{{ filterVariables.length }}</b-badge>
        <span class="mdi mdi-18px text-secondary" :class="variablesExpanded ? 'mdi-chevron-up' : 'mdi-chevron-down'"></span>
      </div>
      <div v-if="variablesExpanded" class="container pb-2 px-0">
        <div class="row"><small class="col-12 mb-1" style="color: var(--gray)"><span class="mdi mdi-information-outline me-1"></span>{{ $t('nav-bar.filters.variablesLegend') }}</small></div>
        <b-form-checkbox class="mb-3" v-model="showUndefinedVariable" switch>
          <span>{{ $t('nav-bar.filters.showUndefinedVariable') }}</span>
        </b-form-checkbox>
        <div v-if="filterVariables.length > 0" role="listbox" aria-label="filter variables">
          <div class="col-12 px-0 pb-1 d-flex align-items-center">
            <span style="width: 1.5rem; flex-shrink: 0"></span>
            <small class="me-2 text-secondary fw-semibold" style="flex: 1; min-width: 0">{{ $t('nav-bar.filters.variable.namePlaceholder') }}</small>
            <small class="me-2 text-secondary fw-semibold" style="flex: 1; min-width: 0">{{ $t('nav-bar.filters.variable.labelPlaceholder') }}</small>
            <span style="width: 2rem; flex-shrink: 0"></span>
          </div>
          <div v-for="(variable, index) of filterVariables" class="col-12 input-group px-0 pb-2 d-flex align-items-center" :key="index"
            role="option" tabindex="-1" :aria-selected="false" draggable="true"
            @dragstart="dragStart(index)" @dragover.prevent="dragOver(index)" @drop="drop(index)"
            :class="{ 'opacity-50': dragIndex === index }">
            <div style="width: 1.5rem; flex-shrink: 0; cursor: grab" class="text-center">
              <span class="mdi mdi-18px mdi-drag text-secondary"></span>
            </div>
            <b-form-input :id="'var-name-' + index" class="rounded me-2" size="sm" :placeholder="$t('nav-bar.filters.variable.namePlaceholder')" v-model="variable.name" :aria-label="$t('nav-bar.filters.variable.name')"></b-form-input>
            <b-form-input :id="'var-label-' + index" class="rounded me-2" size="sm" :placeholder="$t('nav-bar.filters.variable.labelPlaceholder')" v-model="variable.label" :aria-label="$t('nav-bar.filters.variable.label')"></b-form-input>
            <CellActionButton @click="removeFilterVariable(index)" icon="mdi-delete-outline" :title="$t('confirm.delete')"></CellActionButton>
          </div>
        </div>
        <b-button size="sm" variant="outline-secondary" class="mt-2" @click="addFilterVariable()"><span class="mdi mdi-plus"></span> {{ $t('nav-bar.filters.addVariable') }}</b-button>
      </div>
    </div>

    <template v-slot:modal-footer>
      <b-button @click="$refs.filterHandler.hide()" variant="light">{{ $t('confirm.cancel') }}</b-button>
      <b-button @click="createFilter" :disabled="isFormInvalid" variant="primary">{{ mode === 'create' ? $t('nav-bar.filters.addFilter') : $t('nav-bar.filters.updateFilter') }}</b-button>
    </template>
  </b-modal>
</template>

<script>
import { permissionsMixin } from '@/permissions.js'
import CellActionButton from '@/components/common-components/CellActionButton.vue'
import { FilterableSelect, FlowTable } from '@cib/common-frontend'
import { dateExamples, isDateCriteriaKey, toEngineDate } from '@/utils/filterDates.js'
import { setEngineItem } from '@/utils/engineStorage.js'

const candidateOptions = ['candidateGroup', 'candidateGroupExpression',
  'candidateGroups', 'candidateGroupsExpression', 'candidateUser', 'candidateUserExpression']

export default {
  name: 'FilterModal',
  components: { FilterableSelect, FlowTable, CellActionButton },
  props: { tasks: Array, processes: Array, layout2: Boolean },
  mixins: [permissionsMixin],
  emits: [
    'filter-alert',
    'set-filter',
    'filter-updated',
    'select-filter',
    'new-filter-tasks-count'
  ],
  data: function () {
    return {
      mode: 'create',
      matchAllCriteria: true,
      filters: [],
      criterias: [],
      criteriasGrouped: [],
      selectedFilterId: null,
      selectedFilterName: '',
      selectedFilterPriority: 0,
      selectedCriteriaKey: null,
      selectedCriteriaValue: null,
      selectedCriteriaType: null,
      selectedCriteriaVariable: [{ name: '', operator: 'eq', value: '' }],
      invalidDateValue: false,
      criteriasToAdd: [],
      includeAssigned: false,
      isEditing: false,
      criteriaEdited: { key: null, rowIndex: null},
      likeExp: /Like$/, // Matches any string ending with the word "Like"
      showUndefinedVariable: false,
      filterVariables: [],
      variablesExpanded: false,
      dragIndex: null,
    }
  },
  watch: {
    '$store.state.filter.selected': function() {
      this.selectedFilterId = this.$store.state.filter.selected.id
      this.selectedFilterName = this.$store.state.filter.selected.name
      this.selectedFilterPriority = this.$store.state.filter.selected.properties.priority
      this.showUndefinedVariable = this.$store.state.filter.selected.properties.showUndefinedVariable || false
      this.filterVariables = JSON.parse(JSON.stringify(this.$store.state.filter.selected.properties.variables || []))
    },
    selectedCriteriaKey: function(newValue) {
      this.selectCriteria(newValue)
    },
    selectedCriteriaValue: function() {
      this.invalidDateValue = false
    }
  },
  computed: {
    dialogTitle: function() {
      return this.mode === 'edit' ? 'nav-bar.filters.edit' : 'nav-bar.filters.create'
    },
    isNameInvalid: function() {
      const checkNotSelected = this.mode === 'edit' ? this.$store.state.filter.selected.name !== this.selectedFilterName : true
      const checkExists = this.$store.state.filter.list.find(row => { return row.name === this.selectedFilterName })
      const emptyFilterName = this.selectedFilterName.length === 0
      return (checkExists && checkNotSelected) || emptyFilterName
    },
    isFormInvalid: function() {
      const invalidFilter = this.criteriasToAdd.find(row => { return row.key === null })
      return !!this.isNameInvalid || !!invalidFilter || this.selectedFilterName.length === 0
    },
    variableOperators: function() {
      return  [
        { value: 'eq', text: this.$t('nav-bar.filters.operators.txteq'), label: 'nav-bar.filters.operators.eq' },
        { value: 'neq', text: this.$t('nav-bar.filters.operators.txtneq'), label: 'nav-bar.filters.operators.neq' },
        { value: 'gt', text: this.$t('nav-bar.filters.operators.txtgt'), label: 'nav-bar.filters.operators.gt' },
        { value: 'gteq', text: this.$t('nav-bar.filters.operators.txtgteq'), label: 'nav-bar.filters.operators.gteq' },
        { value: 'lt', text: this.$t('nav-bar.filters.operators.txtlt'), label: 'nav-bar.filters.operators.lt' },
        { value: 'lteq', text: this.$t('nav-bar.filters.operators.txtlteq'), label: 'nav-bar.filters.operators.lteq' }
      ]
    },
    existCandidateSelected: function() {
      return this.criteriasToAdd.some(criteria => {
        return candidateOptions.includes(criteria.key)
      })
    }
  },
  created: function() {
    this.selectFilter(this.$store.state.filter.selected.id)
  },
  methods: { // TODO: Refactor, many methods and unnecessary structur,,
    dateExamples,
    // Process variable criteria (saved or added in this dialog) only have name, operator and value, so the label comes from the operator
    getOperatorLabel: function(operator) {
      const variableOperator = this.variableOperators.find(op => op.value === operator)
      return variableOperator ? this.$t(variableOperator.label) : operator ?? ''
    },
    selectFilter: function(value) {
      const selectedFilter = this.$store.state.filter.list.find(filter => {
        return filter.id === value
      })
      if (selectedFilter) {
        this.selectedFilterId = selectedFilter.id
        this.selectedFilterName = selectedFilter.name
        this.selectedFilterPriority = selectedFilter.properties.priority
      }
    },
    createFilter: function() {
      const query = {}
      if (this.matchAllCriteria) {
        this.criteriasToAdd.forEach(criteria => {
          // if key == '...Like' -> value = '%' + value + '%'
          query[criteria.key] = this.fixLike(criteria.key, criteria.value)
        })
        if (this.existCandidateSelected) query.includeAssignedTasks = this.includeAssigned
      } else {
        query.orQueries = []
        query.orQueries.push({})
        this.criteriasToAdd.forEach(criteria => {
          // if key == '...Like' -> value = '%' + value + '%'
          query.orQueries[0][criteria.key] = this.fixLike(criteria.key, criteria.value)
        })
        if (this.existCandidateSelected) query.orQueries[0].includeAssignedTasks = this.includeAssigned
      }
      if (this.mode === 'edit') {
        this.$store.state.filter.selected.name = this.selectedFilterName
        this.$store.state.filter.selected.properties.priority = this.selectedFilterPriority || 0
        this.$store.state.filter.selected.properties.showUndefinedVariable = this.showUndefinedVariable
        this.$store.state.filter.selected.properties.variables = this.getCleanFilterVariables()
        this.$store.state.filter.selected.query = query
        this.$store.dispatch('updateFilter', { filter: this.$store.state.filter.selected }).then(() => {
          this.$emit('filter-alert', { message: 'nav-bar.filters.msgFilterUpdated', filter: this.selectedFilterName })
          this.$refs.filterHandler.hide()
          this.$emit('set-filter', this.$store.state.filter.selected.id)
          this.selectedFilterId = this.$store.state.filter.selected.id
          this.$emit('filter-updated', this.selectedFilter)
        }, () => {
          this.$root.$refs.error.show({ type: 'filterSaveError' })
        })
      } else {
        const filterCreate = {
          id: null,
          resourceType: 'Task',
          name: this.selectedFilterName,
          owner: null,
          query: query,
          properties: {
            color: '#555555',
            showUndefinedVariable: this.showUndefinedVariable,
            description: '',
            refresh: true,
            priority: this.selectedFilterPriority || 0,
            variables: this.getCleanFilterVariables()
          }
        }
        this.$store.dispatch('createFilter', { filter: filterCreate }).then(filter => {
          this.$emit('filter-alert', { message: 'nav-bar.filters.msgFilterCreated', filter: this.selectedFilterName })
          this.$refs.filterHandler.hide()
          this.$emit('set-filter', filter.id)
          this.$emit('select-filter', filter)
          this.$emit('new-filter-tasks-count')
          this.$store.state.filter.selected = filter
          this.selectedFilterId = filter.id
          setEngineItem('filter', JSON.stringify(this.$store.state.filter.selected))
        }, () => {
          this.$root.$refs.error.show({ type: 'filterSaveError' })
        })
      }
    },
    addProcessVariable: function() {
      this.selectedCriteriaVariable.push({ name: '', operator: 'eq', value: '' })
    },
    deleteProcessVariable: function(index) {
      if (this.selectedCriteriaVariable.length > index)
      this.selectedCriteriaVariable.splice(index, 1)
    },
    rowClass: function(item) {
      const stylesForRow = ['row']
      if (item.key === this.criteriaEdited.key ) stylesForRow.push('table-active')
      return stylesForRow
    },
    addCriteria: function() {
      let valueToAdd = []
      if (this.selectedCriteriaType === 'variable') {
        valueToAdd = this.selectedCriteriaVariable
      } else if (this.selectedCriteriaType === 'array') {
        this.selectedCriteriaValue.split(',').forEach(value => {
          valueToAdd.push(value.trim())
        })
      } else valueToAdd = this.selectedCriteriaValue
      if (isDateCriteriaKey(this.selectedCriteriaKey)) {
        valueToAdd = toEngineDate(valueToAdd)
        this.invalidDateValue = valueToAdd === null
        if (this.invalidDateValue) return
      }
      this.criteriasToAdd.push({
        key: this.selectedCriteriaKey,
        name: this.$t('nav-bar.filters.keys.' + this.selectedCriteriaKey),
        value: valueToAdd, type: this.selectedCriteriaType
      })
      this.selectedCriteriaKey = null
      this.selectedCriteriaValue = null
      this.selectedCriteriaType = null
      this.selectedCriteriaVariable = [{ name: '', operator: 'eq', value: '' }]
    },
    updateCriteria: function() {
      let valueToAdd = []
      if (this.selectedCriteriaType === 'variable') {
        valueToAdd = this.selectedCriteriaVariable
      } else if (this.selectedCriteriaType === 'array') {
        this.selectedCriteriaValue.split(',').forEach(value => {
        valueToAdd.push(value.trim())
        })
      } else valueToAdd = this.selectedCriteriaValue
      if (isDateCriteriaKey(this.selectedCriteriaKey)) {
        valueToAdd = toEngineDate(valueToAdd)
        this.invalidDateValue = valueToAdd === null
        if (this.invalidDateValue) return
      }

        this.criteriasToAdd.splice(this.criteriaEdited.rowIndex, 1, {
        key: this.selectedCriteriaKey,
        name: this.$t('nav-bar.filters.keys.' + this.selectedCriteriaKey),
        value: valueToAdd,
        type: this.selectedCriteriaType
        })
        this.selectedCriteriaKey = null
        this.selectedCriteriaValue = null
        this.selectedCriteriaType = null
        this.selectedCriteriaVariable = [{ name: '', operator: 'eq', value: '' }]

        this.cancelEditCriteria()
    },
    deleteCriteria: function(index) {
      this.criteriasToAdd.splice(index, 1)
    },
    editCriteria: function(index) {
      this.isEditing = true
      // so the row of the table doesnt change too when the inputs are modified
      const criteriaToEdit = JSON.parse(JSON.stringify(this.criteriasToAdd[index]))
      this.criteriaEdited = { key: criteriaToEdit.key, rowIndex: index }
      this.selectedCriteriaKey = criteriaToEdit.key
      this.selectCriteria(this.selectedCriteriaKey)
      if(this.selectedCriteriaType === 'array' && criteriaToEdit.value.length > 0) {
        this.selectedCriteriaValue = criteriaToEdit.value.join(', ')
      }
      else if ( this.selectedCriteriaType === 'variable' || Array.isArray(criteriaToEdit.value) && criteriaToEdit.value.length > 0) {
        this.selectedCriteriaVariable = criteriaToEdit.value
        this.selectedCriteriaValue = criteriaToEdit.value[0].value
      } else {
      this.selectedCriteriaValue = criteriaToEdit.value
      }
    },
    cancelEditCriteria: function() {
      this.isEditing = false
      this.selectedCriteriaKey = null
      this.selectedCriteriaValue = null
      this.selectedCriteriaType = null
      this.criteriaEdited = { key: null, rowIndex: null }
    },
    dragStart: function(index) {
      this.dragIndex = index
    },
    dragOver: function(index) {
      if (this.dragIndex === null || this.dragIndex === index) return
      const items = [...this.filterVariables]
      items.splice(index, 0, items.splice(this.dragIndex, 1)[0])
      this.filterVariables = items
      this.dragIndex = index
    },
    drop: function() {
      this.dragIndex = null
    },
    addFilterVariable: function() {
      this.filterVariables.push({ name: '', label: '' })
    },
    removeFilterVariable: function(index) {
      this.filterVariables.splice(index, 1)
    },
    getCleanFilterVariables: function() {
      return this.filterVariables.filter(v => v.name?.trim())
    },
    selectCriteria: function(evt) {
      const criteria = this.criterias.find(option => {
        return option.value === evt
      })
      if (criteria) this.selectedCriteriaType = criteria.type
    },
    showFilterDialog: function(mode) {
      this.mode = mode
      this.criterias = []
      this.criteriasGrouped = []
      this.criteriasToAdd = []
      this.selectedFilterName = ''
      this.selectedFilterPriority = 0
      this.selectedCriteriaKey = null
      this.selectedCriteriaValue = null
      this.selectedCriteriaType = null
      this.includeAssigned = false
      this.selectedCriteriaVariable = [{ name: '', operator: 'eq', value: '' }]
      this.isEditing = false
      this.criteriaEdited = { key: null, rowIndex: null}
      this.showUndefinedVariable = false
      this.filterVariables = []
      this.variablesExpanded = false

      // Prepared criterias
      const auxCriterias = {}
      this.$root.config.filters.forEach(filter => {
        if (filter.group) {
          if (auxCriterias[filter.group] === undefined) {
            auxCriterias[filter.group] = { "label": this.$t('nav-bar.filters.keys.' + filter.group), "options" : [] }
          }
          auxCriterias[filter.group].options.push(
            { value: filter.key, text: this.$t('nav-bar.filters.keys.' + filter.key), type: filter.type })
        } else {
          this.criteriasGrouped.push({ value: filter.key, text: this.$t('nav-bar.filters.keys.' + filter.key), type: filter.type })
        }
        this.criterias.push({ value: filter.key, text: this.$t('nav-bar.filters.keys.' + filter.key), type: filter.type })
      })

      Object.keys(auxCriterias).forEach(group => {
        this.criteriasGrouped.push(auxCriterias[group])
      })

      if(this.criteriasGrouped.length <= 0) this.criteriasGrouped = this.criterias

      if (this.mode === 'edit') {
        this.selectedFilterId = this.$store.state.filter.selected.id
        this.selectedFilterName = this.$store.state.filter.selected.name
        this.selectedFilterPriority = this.$store.state.filter.selected.properties.priority
        this.showUndefinedVariable = this.$store.state.filter.selected.properties.showUndefinedVariable || false
        this.filterVariables = JSON.parse(JSON.stringify(this.$store.state.filter.selected.properties.variables || []))
        this.variablesExpanded = false

        // Not matched all criterias.
        if (!this.$store.state.filter.selected.query) return
        if (this.$store.state.filter.selected.query.orQueries && this.$store.state.filter.selected.query.orQueries.length > 0) {
          this.matchAllCriteria = false
          Object.keys(this.$store.state.filter.selected.query.orQueries[0]).forEach(key => {
            const filterVal = this.$store.state.filter.selected.query.orQueries[0][key]
            if (key === 'includeAssignedTasks') this.includeAssigned = filterVal
            if (!filterVal || (filterVal && filterVal.length === 0)) return
            const index = this.criterias.findIndex(item => {
              return item.value === key
            })
            if (index > -1) {
              this.criteriasToAdd.push({
                key: key,
                name: this.$t('nav-bar.filters.keys.' + key),
                // Exclude percentage values when opening the filter model view
                // to prevent them from being displayed to the user
                value: this.unfixLike(key, filterVal) // if key == '...Like' -> '%' + value + '%' = value
              })
            }
          })
        } else {
          //Match all criterias.
          Object.keys(this.$store.state.filter.selected.query).forEach(key => {
            const filterVal = this.$store.state.filter.selected.query[key]
            if (key === 'includeAssignedTasks') this.includeAssigned = filterVal
            if (!filterVal || (filterVal && filterVal.length === 0)) return
            const index = this.criterias.findIndex(item => {
              return item.value === key
            })
            if (index > -1) {
              this.criteriasToAdd.push({
                key: key,
                name: this.$t('nav-bar.filters.keys.' + key),
                // Exclude percentage values when opening the filter model view
                // to prevent '%' from being displayed to the user
                value: this.unfixLike(key, filterVal) // if key == '...Like' -> '%' + value + '%' = value
              })
            }
          })
        }
      }
      this.$refs.filterHandler.show()
    },
    formatCriteria: function(value) {
      return Array.isArray(value) ? value.join(', ') : value
    },
    fixLike: function(key, value) {
      if (this.likeExp.test(key)) {
        if (value[0] !== '%') {
          value = '%' + value;
        }

        const length = value.length - 1;
        if (value[length] !== '%') {
          value = value + '%';
        }
      }
      return value;
    },
    unfixLike: function(key, value) {
      if (this.likeExp.test(key)) {
        if (value[0] === '%') {
          value = value.slice(1, value.length);
        }

        if (value.slice(-1) === '%') {
          value = value.slice(0, -1);
        }
      }
      return value;
    }
  }
}
</script>
