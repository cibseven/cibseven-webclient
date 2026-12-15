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
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import AdminUsers from '@/components/admin/AdminUsers.vue'
import { AdminService } from '@/services.js'

vi.mock('@/services.js', () => ({
  AdminService: { findUsers: vi.fn() }
}))

const laura = { id: 'lmeier', firstName: 'Laura', lastName: 'Meier' }
const beuerlein = { id: 'kbeuerlein', firstName: 'Klaus', lastName: 'Beuerlein' }

describe('AdminUsers findUsers', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    AdminService.findUsers.mockReset()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  const search = async (filter, vm = { filter, users: [], loading: true }) => {
    AdminUsers.methods.findUsers.call(vm, filter)
    await vi.advanceTimersByTimeAsync(800)
    return vm
  }

  it('searches first and last names case-insensitively and the id exactly', async () => {
    AdminService.findUsers.mockResolvedValue([])

    await search('laura')

    expect(AdminService.findUsers).toHaveBeenCalledTimes(3)
    expect(AdminService.findUsers).toHaveBeenCalledWith({ firstNameLike: '*laura*', likePatternIgnoreCase: true })
    expect(AdminService.findUsers).toHaveBeenCalledWith({ lastNameLike: '*laura*', likePatternIgnoreCase: true })
    expect(AdminService.findUsers).toHaveBeenCalledWith({ id: 'laura' })
  })

  it('merges the three result lists without duplicates and stops loading', async () => {
    AdminService.findUsers.mockImplementation(async (query) => {
      if ('firstNameLike' in query) return [laura]
      if ('lastNameLike' in query) return [beuerlein, laura]
      return [laura]
    })

    const vm = await search('l')

    expect(vm.users).toEqual([laura, beuerlein])
    expect(vm.loading).toBe(false)
  })

  it('ignores the response of a search whose filter has changed in the meantime', async () => {
    let resolveFirstName
    AdminService.findUsers.mockImplementation((query) => 'firstNameLike' in query
      ? new Promise(resolve => { resolveFirstName = resolve })
      : Promise.resolve([]))
    const newerResults = [beuerlein]
    const vm = await search('lau', { filter: 'lau', users: newerResults, loading: true })

    vm.filter = 'beu'
    resolveFirstName([laura])
    await vi.runAllTimersAsync()

    expect(vm.users).toBe(newerResults)
    expect(vm.loading).toBe(true)
  })

  it('stops loading and shows no users when a request fails', async () => {
    AdminService.findUsers.mockImplementation(async (query) => {
      if ('lastNameLike' in query) throw new Error('500')
      return [laura]
    })

    const vm = await search('lau', { filter: 'lau', users: [beuerlein], loading: true })

    expect(vm.users).toEqual([])
    expect(vm.loading).toBe(false)
  })
})
