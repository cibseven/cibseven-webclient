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
import { ENGINE_STORAGE_KEY } from '@/constants.js'

// Entries that hold ids of engine objects, such as filter ids, are kept per engine:
// an id of one engine means nothing on another.

/**
 * @param {string} key
 * @returns {string} The key for the selected engine, or the key itself while no engine is selected
 */
export function engineStorageKey(key) {
  const engineId = localStorage.getItem(ENGINE_STORAGE_KEY)
  return engineId ? `${key}:${engineId}` : key
}

/**
 * Reads the entry of the selected engine. Until it is written for the first time, the entry
 * stored before entries were kept per engine is returned, so callers must check its ids
 * against the engine's own objects.
 *
 * @param {string} key
 * @returns {string|null}
 */
export function getEngineItem(key) {
  return localStorage.getItem(engineStorageKey(key)) ?? localStorage.getItem(key)
}

/**
 * @param {string} key
 * @param {string} value
 */
export function setEngineItem(key, value) {
  localStorage.setItem(engineStorageKey(key), value)
}

/**
 * @param {string} key
 */
export function removeEngineItem(key) {
  localStorage.removeItem(engineStorageKey(key))
}
