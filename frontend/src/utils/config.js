/*
 * Copyright CIB software GmbH and/or licensed to CIB software GmbH
 * under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright
 * ownership. CIB software licenses this file to you under the Apache License,
 * Version 2.0; you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

/*
 * Configuration utility with default values
 * Provides fallback configuration for inherited projects
 */

// Default configuration values
const DEFAULT_CONFIG = {
  supportedLanguages: ["en"],
  theme: "cib",
  taskListTime: "30000",
  warnOnDueExpirationIn: 48,
  permissions: {
    tasklist: { application: ["ACCESS"] },
    cockpit: { application: ["ACCESS"] },
    modeler: { application: ["ACCESS"] },
    displayFilter: { filter: ["READ"] },
    editFilter: { filter: ["UPDATE"] },
    deleteFilter: { filter: ["DELETE"] },
    createFilter: { filter: ["CREATE"] },
    startProcess: {
      processDefinition: ["READ", "CREATE_INSTANCE"],
      processInstance: ["CREATE"]
    },
    displayProcess: { processDefinition: ["READ"] },
    managementProcess: { processDefinition: ["READ"] },
    historyProcess: { processDefinition: ["READ", "READ_HISTORY"] },
    usersManagement: { user: ["ALL"] },
    groupsManagement: { group: ["ALL"] },
    authorizationsManagement: { authorization: ["ALL"] },
    systemManagement: { system: ["ALL"] },
    tenantsManagement: { tenant: ["ALL"] },
    userProfile: { application: ["ALL"] },
    updateInstanceProcessDefinition: { processDefinition: ["UPDATE_INSTANCE"] },
    updateProcessDefinition : { processDefinition: ["UPDATE"] },
    deleteProcessDefinition: { processDefinition: ["DELETE"] },
	  updateProcessInstance: { processInstance: ["UPDATE"] },
  },
  taskSorting: {
    fields: ["created", "dueDate", "name", "assignee", "priority"],
    default: {
      sortOrder: "desc",
      sortBy: "created"
    }
  },
  subProcessFolder: "activities/",
  taskFilter: {
    smartSearch: { options: [] },
    advancedSearch: {
      modalEnabled: false,
      filterEnabled: false,
      criteriaKeys: [],
      processVariables: []
    },
    tasksNumber: {
      enabled: true,
      interval: 60000
    },
    selectedFilterTasksNumber: {
      enabled: true
    }
  },
  dashboard: {
    autoUpdate: {
      enabled: true,
      interval: 60000
    }
  },
  processes: {
    autoUpdate: {
      enabled: false,
      interval: 0
    }
  },
  // Whether the version list is fetched without its history counts. The value has to be the same
  // here, in config.json, in the services default and in the backend: a deployment whose config.json
  // leaves the key out would otherwise fall back to loading the whole history of every version.
  lazyLoadHistory: true,
  processDefinition: {
    instances: {
      // The tab the process definition view opens on. A configured tab that the installation does
      // not have falls back to the first one, so CE keeps working with an EE-only tab configured.
      defaultTab: 'instances',
      // The criteria the instance list and the diagram statistics start from. Date criteria may be
      // relative ('now-14d'); they are resolved per request, never stored resolved.
      defaultQuery: { unfinished: true },
      // Whether the user's last query is restored on the next visit, or every visit starts
      // from defaultQuery.
      rememberLastQuery: true
    }
  },
  layout: {
    showPopoverHowToAssign: true,
    showBusinessKey: true,
    showTaskDetailsSidebar: false,
    showFilterDueDate: true,
    showFilterReminderDate: true,
    showFeedbackButton: false,
    showTaskListManualRefresh: true,
    disableCandidateUsers: false,
    showProcessName: true,
    showSupportInfo: false,
    showInfoAndHelp: true,
    showChat: false,
    showUserSettings: true,
    showStatusBar: true
  },
  admin: {
    resourcesTypes: {
      "0": { "id": "0", "key": "application", "permissions": ["ACCESS"] },
      "4": { "id": "4", "key": "authorization", "permissions": ["READ","UPDATE","CREATE","DELETE"] },
      "13": { "id": "13", "key": "batch", "permissions": [
        "READ","CREATE","DELETE","READ_HISTORY","DELETE_HISTORY","CREATE_BATCH_MIGRATE_PROCESS_INSTANCES",
        "CREATE_BATCH_MODIFY_PROCESS_INSTANCES","CREATE_BATCH_RESTART_PROCESS_INSTANCES","CREATE_BATCH_DELETE_RUNNING_PROCESS_INSTANCES",
        "CREATE_BATCH_DELETE_FINISHED_PROCESS_INSTANCES","CREATE_BATCH_DELETE_DECISION_INSTANCES","CREATE_BATCH_SET_JOB_RETRIES",
        "CREATE_BATCH_SET_REMOVAL_TIME","CREATE_BATCH_SET_EXTERNAL_TASK_RETRIES",
        "CREATE_BATCH_UPDATE_PROCESS_INSTANCES_SUSPEND","CREATE_BATCH_SET_VARIABLES","CREATE_BATCH_DELETE_DEPLOYMENTS","CREATE_BATCH_CORRELATE_MESSAGE"
      ] },
      "10": { "id": "10", "key": "decisionDefinition", "permissions": ["READ","UPDATE","CREATE_INSTANCE","READ_HISTORY","DELETE_HISTORY"] },
      "14": { "id": "14", "key": "decisionRequirements", "permissions": ["READ"] },
      "9": { "id": "9", "key": "deployment", "permissions": ["CREATE","READ","DELETE"] },
      "5": { "id": "5", "key": "filter", "permissions": ["READ","UPDATE","CREATE","DELETE"] },
      "2": { "id": "2", "key": "group", "permissions": ["READ","UPDATE","CREATE","DELETE"] },
      "3": { "id": "3", "key": "groupMembership", "permissions": ["CREATE","DELETE"] },
      "20": { "id": "20", "key": "historicProcessInstance", "permissions": ["READ"] },
      "19": { "id": "19", "key": "historicTask", "permissions": ["READ","READ_VARIABLE"] },
      "17": { "id": "17", "key": "userOperationLogCategory", "permissions": ["READ","DELETE","UPDATE"] },
      "6": { "id": "6", "key": "processDefinition", "permissions": [
        "READ","UPDATE","DELETE","SUSPEND","CREATE_INSTANCE","READ_INSTANCE","UPDATE_INSTANCE",
        "RETRY_JOB","SUSPEND_INSTANCE","DELETE_INSTANCE","MIGRATE_INSTANCE","READ_TASK",
        "UPDATE_TASK","TASK_ASSIGN","TASK_WORK","READ_TASK_VARIABLE","READ_HISTORY","READ_HISTORY_VARIABLE",
        "DELETE_HISTORY","READ_INSTANCE_VARIABLE","UPDATE_INSTANCE_VARIABLE","UPDATE_TASK_VARIABLE","UPDATE_HISTORY"
      ] },
      "8": { "id": "8", "key": "processInstance", "permissions": ["CREATE","READ","UPDATE","DELETE","RETRY_JOB","SUSPEND","UPDATE_VARIABLE"] },
      "11": { "id": "11", "key": "tenant", "permissions": ["READ","UPDATE","CREATE","DELETE"] },
      "7": { "id": "7", "key": "task", "permissions": ["CREATE","READ","UPDATE","DELETE","TASK_ASSIGN","TASK_WORK","UPDATE_VARIABLE","READ_VARIABLE"] },
      "21": { "id": "21", "key": "system", "permissions": ["READ","SET","DELETE"] },
      "1": { "id": "1", "key": "user", "permissions": ["READ","UPDATE","CREATE","DELETE"] }
    }
  },
  notifications: {
    tasks: {
      enabled: false,
      interval: 30000
    }
  },
  filters: [
    { "key": "processInstanceId", "text": "processInstanceId", "type": "text", "group": "processInstanceGroup" },
    { "key": "processInstanceBusinessKey", "text": "processInstanceBusinessKey", "type": "text", "group": "processInstanceGroup" },
    { "key": "processDefinitionId", "text": "processDefinitionId", "type": "text", "group": "processDefinitionGroup" },
    { "key": "processDefinitionKey", "text": "processDefinitionKey", "type": "text", "group": "processDefinitionGroup" },
    { "key": "assignee", "text": "assignee", "type": "text", "group": "usersGroup" },
    { "key": "candidateGroup", "text": "candidateGroup", "type": "text", "group": "usersGroup" },
    { "key": "candidateUser", "text": "candidateUser", "type": "text", "group": "usersGroup" },
    { "key": "taskDefinitionKey", "text": "taskDefinitionKey", "type": "text", "group": "taskGroup" },
    { "key": "name", "text": "name", "type": "text", "group": "taskGroup" },
    { "key": "priority", "text": "priority", "type": "text", "group": "taskGroup" },
    { "key": "createdBefore", "text": "createdBefore", "type": "text", "group": "datesGroup" },
    { "key": "dueBefore", "text": "dueBefore", "type": "text", "group": "datesGroup" },
    { "key": "dueAfter", "text": "dueAfter", "type": "text", "group": "datesGroup" }
  ],
  modeler: {
    excludeTemplates: [],
    filterBpmn: [
      { "name": "User Task", "type": "bpmn:UserTask", "color": "#E10030" },
      { "name": "Service Task", "type": "bpmn:ServiceTask", "color": "#003DE1" },
      { "name": "Send Task", "type": "bpmn:SendTask", "color": "#2AD300" },
      { "name": "Receive Task", "type": "bpmn:ReceiveTask", "color": "#BEB005" },
      { "name": "Business Rule Task", "type": "bpmn:BusinessRuleTask", "color": "#A300CF" },
      { "name": "Manual Task", "type": "bpmn:ManualTask", "color": "#9D3F05" },
      { "name": "Script Task", "type": "bpmn:ScriptTask", "color": "#F9B100" },
      { "name": "Call Activity", "type": "bpmn:CallActivity", "color": "#059DBB" }
    ],
    filterBpmnOpacity: "0.4"
  },
  deepLinks: {
    processDefinition: [],
    processInstance: [],
    decisionDefinition: [],
    decisionInstance: []
  }
}

/**
 * Deep merge two objects, with source taking precedence
 * @param {Object} target - The target object
 * @param {Object} source - The source object
 * @returns {Object} - Merged object
 */
export function deepMerge(target, source) {
  const result = { ...target }

  for (const key in source) {
    if (source[key] && typeof source[key] === 'object' && !Array.isArray(source[key])) {
      result[key] = deepMerge(target[key] || {}, source[key])
    } else {
      result[key] = source[key]
    }
  }

  return result
}

/**
 * Applies default configuration values to the provided config
 * @param {Object} config - The configuration object from config.json
 * @returns {Object} - Configuration with defaults applied
 */
export function applyConfigDefaults(config) {
  return deepMerge(DEFAULT_CONFIG, config || {})
}

/**
 * Whether the backend reports the modeler on. The one check for the modeler route's guard, the navigation and
 * the viewers, so they cannot disagree: a backend that does not report it (e.g. 2.2) has no modeler.
 * @param {Object} config - The loaded configuration
 * @returns {boolean}
 */
export function isModelerEnabled(config) {
  return config?.modelerEnabled === true
}

