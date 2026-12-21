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
 * The configuration defaults. They are the shipped config.json itself, read at build time, so there is no
 * second list that could drift from it: a deployment's config.json is merged over it, and a file that sets
 * a single key gives the same configuration as the shipped file with that key changed.
 */
import SHIPPED_CONFIG from '../../public/config.json'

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
 * Merges configurations over the shipped config.json, in order: the last one wins. One argument is the
 * configuration loaded from config.json; an embedding application (e.g. -ee) passes its own defaults first.
 * The result is a copy: changing it in place (e.g. sorting `supportedLanguages`) leaves the defaults as they are.
 * @param {...Object} configs - The configurations; a missing one is skipped
 * @returns {Object} - Configuration with defaults applied
 */
export function applyConfigDefaults(...configs) {
  return configs.reduce((merged, config) => deepMerge(merged, config || {}), structuredClone(SHIPPED_CONFIG))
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

