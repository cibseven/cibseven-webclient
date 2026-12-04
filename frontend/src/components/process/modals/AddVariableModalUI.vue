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
  <b-modal ref="addVariable"
    :title="computedTitle"
    @shown="onShown">

    <div v-if="loading && !error">
      <p class="text-center p-4"><BWaitingBox class="d-inline me-2" styling="width: 35px"></BWaitingBox> {{ $t('admin.loading') }}</p>
    </div>

    <div v-else-if="!showOnlyError">

      <!-- Name -->
      <b-form-group label-for="add-var-name">
        <template #label>{{ $t('process-instance.variables.name') }} <span v-if="!editMode" class="text-danger">*</span></template>
        <b-form-input id="add-var-name" ref="variableName" v-model="name"
          @focus="isNameFocused = true, nameFocused++"
          @blur="isNameFocused = false"
          :disabled="!computedAllowEditName"
          :class="{ 'is-invalid': !name && (!isNameFocused || nameFocused > 2) }"
          :state="nameError ? false : null"
          :aria-describedby="nameError ? 'add-var-name-error' : null"
        ></b-form-input>
        <div v-if="nameError" id="add-var-name-error" class="invalid-feedback">{{ nameError }}</div>
      </b-form-group>

      <!-- Type -->
      <b-form-group :label="$t('process-instance.variables.type')" label-for="add-var-type">
        <b-form-select id="add-var-type" v-model="type" :options="types"  class="mb-0" :disabled="disabled || saving || loading"></b-form-select>
      </b-form-group>

      <!-- Object Type Name -->
      <div v-if="type === 'Object'">
        <b-form-group label-for="add-var-object-type">
          <template #label>{{ $t('process-instance.variables.objectTypeName') }} <span class="text-danger">*</span></template>
          <b-form-input id="add-var-object-type" v-model="objectTypeName" :disabled="disabled || saving || loading"></b-form-input>
        </b-form-group>
        <b-form-group label-for="add-var-serialization">
          <template #label>{{ $t('process-instance.variables.serializationDataFormat') }} <span class="text-danger">*</span></template>
          <b-form-input id="add-var-serialization" v-model="serializationDataFormat" :disabled="disabled || saving || loading"></b-form-input>
        </b-form-group>
      </div>

      <!-- Value -->
      <b-form-group class="p-0 mb-0" v-if="type !== 'Null'" label-for="add-var-value">

        <!-- Label -->
        <template #label v-if="type !== 'File' && (!editMode || (type !== 'Object'))">
          {{ $t('process-instance.variables.value') }}
          <span v-if="type === 'Json' && !disabled" class="text-danger">*</span>
        </template>
        <p v-if="value === null"><small class="form-text text-muted">Null value is specified.</small></p>

        <!-- Input: Boolean -->
        <div v-if="type === 'Boolean'" class="d-flex justify-content-end">
          <span class="me-2">{{ value ? $t('process.true') : $t('process.false') }}</span>
          <b-form-checkbox
            v-model="value" switch
            :title="value ? $t('process.true') : $t('process.false')"
            :disabled="disabled || saving || loading"></b-form-checkbox>
        </div>

        <!-- Input: Number Types -->
        <b-form-input v-else-if="['Short', 'Integer', 'Long', 'Double'].includes(type)"
          id="add-var-value"
          ref="numberValue"
          v-model="value" type="number" :class="{ 'is-invalid': valueValidationError !== null }"
          :disabled="disabled || saving || loading"></b-form-input>

        <!-- Input: Date -->
        <template v-else-if="type === 'Date'">
          <b-form-input v-if="disabled"
            id="add-var-value"
            v-model="value" type="text" :class="{ 'is-invalid': valueValidationError !== null }"
            :disabled="true"></b-form-input>
          <b-form-datepicker v-else
            v-model="value"
            :disabled="disabled || saving || loading"></b-form-datepicker>
        </template>

        <!-- Input: Null -->
        <div v-else-if="type === 'Null'"></div>

        <!-- Input: File -->
        <div v-else-if="type === 'File' && allowFileUpload">
          <b-form-file id="add-var-file" placeholder="" :browse-text="$t('process-instance.selectFile')" :disabled="disabled || saving || loading" v-model="fileToUpload">
            <template #label>
              {{ $t('process-instance.upload') }} <span class="text-danger">*</span>
            </template>
          </b-form-file>
        </div>

        <!-- Input: Object (only in edit mode) -->
        <b-tabs v-else-if="editMode && type === 'Object'" :activeTab="1">
          <b-tab id="1" :title="$t('process-instance.variables.value')">
            <label class="visually-hidden" for="textValueDeserialized">{{ $t('process-instance.variables.value') }}</label>
            <textarea
              ref="textValue"
              id="textValueDeserialized"
              class="form-control mt-2"
              :class="{ 'is-invalid': valueValidationError !== null }"
              rows="5"
              :placeholder="$t('process-instance.variables.enterValue')"
              :aria-label="$t('process-instance.variables.value')"
              v-model="value"
              :disabled="disabled || saving || loading">
            </textarea>
          </b-tab>
          <b-tab id="2" :title="$t('process-instance.variables.valueSerialized')">
            <label class="visually-hidden" for="textValueSerialized">{{ $t('process-instance.variables.valueSerialized') }}</label>
            <textarea
              id="textValueSerialized"
              class="form-control mt-2"
              rows="5"
              :aria-label="$t('process-instance.variables.valueSerialized')"
              v-model="valueSerialized"
              :disabled="true"></textarea>
          </b-tab>
        </b-tabs>

        <!-- Input: String, Json, Xml, Object -->
        <template v-else>
          <label class="visually-hidden" for="textValue">{{ $t('process-instance.variables.value') }}</label>
          <textarea
            ref="textValue"
            id="textValue"
            class="form-control"
            :class="{ 'is-invalid': valueValidationError !== null }"
            rows="5"
            :placeholder="$t('process-instance.variables.enterValue')"
            :disabled="disabled || saving || loading"
            v-model="value">
          </textarea>
        </template>

        <!-- Validation Error -->
        <div v-if="valueValidationError" class="invalid-feedback">
          {{ valueValidationError }}
        </div>
      </b-form-group>
    </div>

    <div v-if="error" class="text-danger d-flex align-items-center" :class="showOnlyError ? '' : 'alert alert-danger mt-4 mb-2'">
      <div class="me-4">
          <span class="mdi-36px mdi mdi-alert-octagon-outline text-danger"></span>
      </div>
      <div>
        <p class="ms-0">{{ error }}</p>
      </div>
    </div>

    <template v-slot:modal-footer>
      <div class="row w-100 me-0">
        <div class="col-2 p-0">
          <BWaitingBox v-if="saving" class="d-inline me-2" styling="width: 30px"></BWaitingBox>
        </div>
        <div class="col-10 p-0 d-flex justify-content-end gap-2">
          <b-button v-if="disabled || showOnlyError" @click="$refs.addVariable.hide()">{{ $t('confirm.close') }}</b-button>
          <template v-else>
            <b-button @click="$refs.addVariable.hide()" variant="light">{{ $t('confirm.cancel') }}</b-button>
            <b-button :disabled="isSubmitDisabled" @click="onSubmit" variant="primary">{{ computedSubmitButtonText }}</b-button>
          </template>
        </div>
      </div>
    </template>
  </b-modal>
</template>

<script>
import { moment } from '@/globals.js'
import { BWaitingBox } from '@cib/common-frontend'

export default {
  name: 'AddVariableModalUI',
  components: { BWaitingBox },
  props: {
    editMode: {
      type: Boolean,
      default: false
    },
    disabled: {
      type: Boolean,
      default: false
    },
    runtimeVariable: {
      type: Boolean,
      default: false
    },
    loading: {
      type: Boolean,
      default: false
    },
    saving: {
      type: Boolean,
      default: false
    },
    error: {
      type: String,
      default: ''
    },
    allowFileUpload: {
      type: Boolean,
      default: true
    },
    /**
     * Allow editing name in edit mode.
     * For add mode, name is always editable.
     */
    allowEditName: {
      type: Boolean,
      default: false
    },
    showOnlyError: {
      type: Boolean,
      default: false
    }
  },
  emits: [ 'add-variable' ],
  data: function() {
    return {
      name: '',
      nameFocused: 0,
      isNameFocused: true,
      type: 'String',
      value: '',
      valueSerialized: '',
      objectTypeName: '',
      serializationDataFormat: '',
      fileToUpload: null,
    }
  },
  watch: {
    'type': function(type) {
      if (type === 'Boolean') {
        this.value = true
      }
      else if (type === 'Date') {
        this.value = this.currentDate()
      }
      else if (type === 'String') {
        if (this.value == null) {
          this.value = ''
        }
        else if (this.value === 0 || this.value === 0.0 || this.value === false || this.value === true || this.value === '{}') {
          this.value = ''
        }
        else {
          this.value = '' + this.value
        }
      }
      else if (['Short', 'Integer', 'Long'].includes(type)) {
        if (this.value === true) {
          this.value = 1
        }
        else if (this.value === false) {
          this.value = 0
        }
        else if (this.value == null || this.value === '' || Number.isNaN(this.value) || Number.isNaN(Number(this.value))) {
          this.value = 0
        }
        else {
          this.value = Math.trunc(Number(this.value))
        }
      }
      else if ('Double' === type) {
        if (this.value == null || this.value === '' || Number.isNaN(this.value) || Number.isNaN(Number(this.value))) {
          this.value = 0
        }
        else {
          this.value = Number(this.value)
        }
      }
      else if (type === 'Null') {
        this.value = null
      }
      else if (type === 'File') {
        // this.value = null // no need to reset value for File type as user might change his mind
        this.fileToUpload = null
      }
      else if (type === 'Object') {
        if (this.value === null || this.value === 0 || this.value === 0.0 || this.value === false || this.value === true || this.value === '{}') {
          this.value = ''
        }
        else if (typeof this.value === 'string' && this.verifyJson(this.value) === null) {
          try {
            const obj = JSON.parse(this.value)
            this.value = JSON.stringify(obj, null, 2)

            if (!this.objectTypeName) {
              if (Array.isArray(obj)) this.objectTypeName = 'java.util.List'
              if (obj instanceof Object) this.objectTypeName = 'java.util.Map'
              else this.objectTypeName = ''
            }

            if (!this.serializationDataFormat && this.objectTypeName) {
              this.serializationDataFormat = 'application/json'
            }
          } catch {
            this.value = '' + this.value
          }
        }
        else {
          this.value = '' + this.value
        }
      }
      else if (type === 'Json') {
        if (typeof this.value === 'string' && this.verifyJson(this.value) === null) {
          try {
            const obj = JSON.parse(this.value)
            this.value = JSON.stringify(obj, null, 2)
          } catch {
            this.value = '{}'
          }
        }
        else {
          this.value = '{}'
        }
      }
      else if (type === 'Xml') {
        this.value = ''
      }
      else this.value = ''
    }
  },
  computed: {
    computedTitle: function() {
      if (this.disabled) {
        return this.runtimeVariable ? this.$t('process-instance.variables.runtimeVariable.title') : this.$t('process-instance.variables.historicVariable.title')
      }
      return this.editMode ? this.$t('process-instance.variables.editVariable.title') : this.$t('process-instance.addVariable')
    },
    computedSubmitButtonText: function() {
      if (this.type === 'File') {
        return this.$t('process-instance.upload')
      }
      return this.editMode ? this.$t('process-instance.save') : this.$t('process-instance.addVariable')
    },
    computedAllowEditName: function() {
      if (this.disabled || this.saving || this.loading) {
        return false
      }

      if (this.editMode) {
        return this.allowEditName
      }
      else {
        return true // always allow editing name in add mode
      }
    },
    types: function() {
      return [
        {
          label: 'Basic',
          options: [
            { text: 'Boolean', value: 'Boolean' },
            { text: 'Date', value: 'Date' },
            { text: 'String', value: 'String' },
          ]
        },
        {
          label: 'Numbers',
          options: [
            { text: 'Short', value: 'Short' },
            { text: 'Integer', value: 'Integer' },
            { text: 'Long', value: 'Long' },
            { text: 'Double', value: 'Double' },
          ]
        },
        {
          label: 'Objects',
          options: [
            { text: 'Null', value: 'Null' },
            ...(this.allowFileUpload ? [{ text: 'File', value: 'File' }] : []),
            { text: 'Object', value: 'Object' },
            { text: 'Json', value: 'Json' },
            { text: 'Xml', value: 'Xml' }
          ]
        },
      ]
    },
    valueValidationError: function() {
      if (this.value === undefined) return 'Value is required'

      switch (this.type) {
        case 'Boolean': {
          if (this.value === null) return null
          if (typeof this.value !== 'boolean') {
            return 'Invalid boolean value'
          }
          return null
        }
        case 'Date': {
          if (this.value === null) return null
          if (typeof this.value !== 'string') {
            return 'Invalid string value'
          }
          if (this.value.trim() === '') {
            return null
          }
          if (!moment(this.value, moment.ISO_8601, true).isValid()) {
            return 'Invalid date format'
          }
          return null
        }
        case 'String': {
          if (this.value === null) return null
          if (typeof this.value !== 'string') {
            return 'Invalid string value'
          }
          return null
        }
        case 'Short':
        case 'Integer':
        case 'Long':
        case 'Double': {
          if (this.value === null) return null
          if (this.value === '' || Number.isNaN(this.value) || Number.isNaN(Number(this.value))) {
            return 'Invalid number'
          }

          if (this.type === 'Short') {
            if (this.value < -32768 || this.value > 32767) {
              return 'Out of range: -32768 ... 32767'
            }
            // if floating point number
            if (!Number.isInteger(Number(this.value))) {
              return 'Invalid Short value: must be an short integer'
            }
          }
          else if (this.type === 'Integer') {
            if (this.value < -2147483648 || this.value > 2147483647) {
              return 'Out of range: -2147483648 ... 2147483647'
            }
            // if floating point number
            if (!Number.isInteger(Number(this.value))) {
              return 'Invalid Integer value: must be an integer'
            }
          }
          else if (this.type === 'Long') {
            if (this.value < -Number.MAX_SAFE_INTEGER || this.value > Number.MAX_SAFE_INTEGER) {
              return 'Out of range: -' + Number.MAX_SAFE_INTEGER + ' ... ' + Number.MAX_SAFE_INTEGER
            }
            // if floating point number
            if (!Number.isInteger(Number(this.value))) {
              return 'Invalid Long value: must be an Long integer'
            }
          }

          return null
        }
        case 'Null': {
          if (this.value === null) return null
          return this.value === null ? null : 'Value must be null'
        }
        case 'File': {
          // no validation
          // Edit mode should not be used for existing File variables
          return null
        }
        case 'Object': {
          if (this.value === null) return null

          // based on serialization format
          switch (this.serializationDataFormat) {
            case 'application/json': {
              return this.verifyJson(this.value)
            }
          }

          if (this.value.trim() === '') {
            return null
          }

          return null
        }
        case 'Json': {
          return this.verifyJson(this.value)
        }
        case 'Xml': {
          if (this.value === null) return null
          if (this.value.trim() === '') {
            return null
          }

          const parser = new DOMParser()
          const xmlDoc = parser.parseFromString(this.value, 'text/xml')
          const error = xmlDoc.getElementsByTagName('parsererror')
          if (error?.length > 0) {
            return error[0].textContent || error[0].innerText
          }
          break
        }
        default:
          return 'Unknown type: ' + this.type
      }

      return null
    },
    // The name goes into the URL path when the variable is saved, read or deleted: Tomcat rejects an encoded
    // "/" or "\" and browsers fold "." and ".." as dot segments
    nameError: function() {
      if (this.editMode && !this.allowEditName) return null
      const name = this.name ?? ''
      if (/[/\\]/.test(name) || name === '.' || name === '..') {
        return this.$t('process-instance.variables.nameNotInUrl')
      }
      return null
    },
    isSubmitDisabled: function() {
      if (this.disabled) {
        return true // Disable save if modal is in disabled state
      }
      if (this.saving || this.loading) {
        return true // Disable save if already saving or loading
      }
      if (!this.name || this.nameError) {
        return true // Disable save if name is empty or cannot be part of a URL
      }
      if (this.type === 'File' && this.fileToUpload === null) {
        return true // Disable save if file is not selected
      }
      else if (this.type === 'Object') {
        if (!this.objectTypeName ||
            this.objectTypeName.toString().trim().length === 0 ||
            !this.serializationDataFormat ||
            this.serializationDataFormat.toString().trim().length === 0) {
          return true
        }
      }
      if (this.valueValidationError !== null) {
        return true // Disable save if form is not valid
      }
      return false // Enable save
    }
  },
  methods: {
    currentDate: function() {
      return moment(new Date()).startOf('day').format('YYYY-MM-DDTHH:mm:ss.SSSZZ')
    },

    verifyJson: function(value) {
      if (value === null) return null
      if (typeof value !== 'string') {
        return 'Invalid JSON value'
      }
      if (value.trim() === '') {
        return null
      }
      try {
        JSON.parse(value)
        return null
      } catch (e) {
        return e.message
      }
    },

    reset: function() {
      this.name = ''
      this.nameFocused = 0
      this.isNameFocused = true
      this.type = 'String'
      this.value = ''
      this.valueSerialized = ''
      this.objectTypeName = ''
      this.serializationDataFormat = ''
      this.fileToUpload = null
    },

    setData: function(variable = {}) {
      if (variable !== null && Object.keys(variable).length > 0) {
        this.name = variable?.name || ''
        this.type = variable?.type || 'String'

        this.$nextTick(() => {
          // wait until type watcher sets correct default value
          // and then override with provided value

          if (variable?.value === null || variable?.value === undefined || !Object.prototype.hasOwnProperty.call(variable, 'value')) {
            this.value = null
          }
          else {
            this.value = variable?.value
          }

          this.valueSerialized = variable?.valueSerialized || ''
          this.objectTypeName = variable?.valueInfo?.objectTypeName || ''
          this.serializationDataFormat = variable?.valueInfo?.serializationDataFormat || ''
        })
      }
    },

    show: function(variable = {}) {
      this.reset()
      this.setData(variable)
      this.$refs.addVariable.show()
    },

    hide: function() {
      this.$refs.addVariable.hide()
    },

    onShown: function() {
      this.$nextTick(() => {
        if (this.error) return
        if (this.editMode) {
          switch (this.type) {
            case 'Short':
            case 'Integer':
            case 'Long':
            case 'Double':
              this.$refs.numberValue?.focus()
              break
            case 'Date':
            case 'File':
            case 'Boolean':
              // no focusable input
              break
            case 'String':
            case 'Object':
            case 'Json':
            case 'Xml':
              this.$refs.textValue?.focus()
              break
          }
        }
        else {
          this.$refs.variableName?.focus()
        }
      })
    },

    onSubmit: function() {
      let variable = {
        name: this.name,
        type: this.type,
        value: this.value,
        valueInfo: {
          objectTypeName: this.objectTypeName,
          serializationDataFormat: this.serializationDataFormat,
        }
      }
      if (variable.type === 'Null') variable.value = null
      if (variable.type === 'Date') variable.value = moment(variable.value).format('YYYY-MM-DDTHH:mm:ss.SSSZZ')
      if (variable.type !== 'Object') delete variable.valueInfo
      if (variable.type === 'File') {
        variable = {
          name: this.name,
          type: this.type,
          file: this.fileToUpload,
        }
      }

      // minimize value
      if (variable.type === 'Json') {
        variable.value = JSON.stringify(JSON.parse(variable.value))
      }

      this.$emit('add-variable', variable)
    },
  }
}
</script>
