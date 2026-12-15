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
  AdminService: { findUsers: vi.fn(), deleteUser: vi.fn() }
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

  describe('when the filter changes while the search is running', () => {
    // Starts a search for 'lau' whose first-name request stays pending, then sets the filter to newFilter
    // and lets the response arrive
    const changeFilterDuringSearch = async (newFilter) => {
      let resolveFirstName
      AdminService.findUsers.mockImplementation((query) => 'firstNameLike' in query
        ? new Promise(resolve => { resolveFirstName = resolve })
        : Promise.resolve([]))
      const newerResults = [beuerlein]
      const vm = await search('lau', {
        filter: 'lau', users: newerResults, loading: true, firstResult: 40, loadUsers: vi.fn()
      })
      vm.filter = newFilter
      resolveFirstName([laura])
      await vi.runAllTimersAsync()
      return { vm, newerResults }
    }

    it('ignores the response and leaves the list to the newer search', async () => {
      const { vm, newerResults } = await changeFilterDuringSearch('beu')

      expect(vm.users).toBe(newerResults)
      expect(vm.loading).toBe(true)
      expect(vm.loadUsers).not.toHaveBeenCalled()
    })

    it('ignores the response and leaves the list to the user list reload when the filter was cleared', async () => {
      const { vm, newerResults } = await changeFilterDuringSearch('')

      expect(vm.users).toBe(newerResults)
      expect(vm.loading).toBe(true)
      expect(vm.loadUsers).not.toHaveBeenCalled()
    })

    it.each(['la', 'l'])('loads the full user list when the new filter %j is too short to start a search', async (filter) => {
      const { vm, newerResults } = await changeFilterDuringSearch(filter)

      expect(vm.users).toBe(newerResults)
      expect(vm.firstResult).toBe(0)
      expect(vm.loadUsers).toHaveBeenCalledWith()
    })
  })

  it('keeps the matches of the requests that succeeded when one fails', async () => {
    AdminService.findUsers.mockImplementation(async (query) => {
      if ('id' in query) throw new Error('400')
      if ('lastNameLike' in query) return [beuerlein]
      return [laura]
    })

    const vm = await search('lau')

    expect(vm.users).toEqual([laura, beuerlein])
    expect(vm.loading).toBe(false)
  })

  it('stops loading and shows no users when all requests fail', async () => {
    AdminService.findUsers.mockRejectedValue(new Error('500'))

    const vm = await search('lau', { filter: 'lau', users: [beuerlein], loading: true })

    expect(vm.users).toEqual([])
    expect(vm.loading).toBe(false)
  })
})

describe('AdminUsers loadUsers', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    AdminService.findUsers.mockReset()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  const load = async (filter, showMore = false) => {
    const vm = { filter, firstResult: 0, maxResults: 40, users: [beuerlein], loading: true }
    AdminService.findUsers.mockResolvedValue([laura])
    AdminUsers.methods.loadUsers.call(vm, showMore)
    await vi.advanceTimersByTimeAsync(800)
    return vm
  }

  it('shows the full user list when no search is running', async () => {
    const vm = await load('')

    expect(AdminService.findUsers).toHaveBeenCalledWith({ firstResult: 0, maxResults: 40 })
    expect(vm.users).toEqual([laura])
    expect(vm.loading).toBe(false)
  })

  it('appends the next page when showing more', async () => {
    const vm = await load('', true)

    expect(vm.users).toEqual([beuerlein, laura])
  })

  it('shows the full user list for a filter too short to start a search', async () => {
    const vm = await load('la')

    expect(vm.users).toEqual([laura])
  })

  it('ignores the full user list when a search started meanwhile', async () => {
    const vm = await load('lau')

    expect(vm.users).toEqual([beuerlein])
    expect(vm.loading).toBe(true)
  })

  it('keeps the current list and stops loading when the request fails', async () => {
    const vm = { filter: '', firstResult: 0, maxResults: 40, users: [beuerlein], loading: true }
    AdminService.findUsers.mockRejectedValue(new Error('500'))

    AdminUsers.methods.loadUsers.call(vm)
    await vi.advanceTimersByTimeAsync(800)

    expect(vm.users).toEqual([beuerlein])
    expect(vm.loading).toBe(false)
  })
})

describe('AdminUsers remove', () => {
  beforeEach(() => {
    AdminService.deleteUser.mockReset().mockResolvedValue()
  })

  const remove = async (filter) => {
    const vm = { filter, firstResult: 40, users: [laura, beuerlein], userSelected: laura, loadUsers: vi.fn() }
    await AdminUsers.methods.remove.call(vm, laura)
    return vm
  }

  it('drops the deleted user from the search results', async () => {
    const vm = await remove('lau')

    expect(AdminService.deleteUser).toHaveBeenCalledWith('lmeier')
    expect(vm.users).toEqual([beuerlein])
    expect(vm.userSelected).toBeNull()
    expect(vm.loadUsers).not.toHaveBeenCalled()
  })

  it.each(['', 'la'])('reloads the full user list from the start for the filter %j', async (filter) => {
    const vm = await remove(filter)

    expect(vm.userSelected).toBeNull()
    expect(vm.firstResult).toBe(0)
    expect(vm.loadUsers).toHaveBeenCalledWith()
  })
})
