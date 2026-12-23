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
import { describe, it, expect, beforeEach } from 'vitest'
import { engineStorageKey, getEngineItem, setEngineItem, removeEngineItem } from '@/utils/engineStorage.js'
import { ENGINE_STORAGE_KEY } from '@/constants.js'

describe('engineStorage', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('keeps an entry per selected engine', () => {
    localStorage.setItem(ENGINE_STORAGE_KEY, 'a')
    setEngineItem('filter', 'of a')
    localStorage.setItem(ENGINE_STORAGE_KEY, 'b')
    setEngineItem('filter', 'of b')

    expect(localStorage.getItem('filter:a')).toBe('of a')
    expect(getEngineItem('filter')).toBe('of b')
    localStorage.setItem(ENGINE_STORAGE_KEY, 'a')
    expect(getEngineItem('filter')).toBe('of a')
  })

  it('uses the plain key while no engine is selected', () => {
    expect(engineStorageKey('filter')).toBe('filter')

    setEngineItem('filter', 'x')

    expect(localStorage.getItem('filter')).toBe('x')
  })

  // Entries written before they were kept per engine are still read, until the engine has its own
  it('falls back to the entry without an engine until the engine has its own', () => {
    localStorage.setItem('favoriteFilters', '["old"]')
    localStorage.setItem(ENGINE_STORAGE_KEY, 'a')

    expect(getEngineItem('favoriteFilters')).toBe('["old"]')

    setEngineItem('favoriteFilters', '[]')

    expect(getEngineItem('favoriteFilters')).toBe('[]')
  })

  it('removes only the entry of the selected engine', () => {
    localStorage.setItem(ENGINE_STORAGE_KEY, 'a')
    setEngineItem('filter', 'of a')
    localStorage.setItem('filter:b', 'of b')

    removeEngineItem('filter')

    expect(localStorage.getItem('filter:a')).toBeNull()
    expect(localStorage.getItem('filter:b')).toBe('of b')
  })
})
