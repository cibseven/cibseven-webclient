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

import { AdminService } from "@/services.js"

const GroupStore = {
  state: {
    listCandidates: [],
    searchGroups: [],
    groupIdMap: {},
    pendingGroupsMap: {}
  },
  mutations: {
    addGroupDisplayNames: function(state, { groupIds, groupMap }) {
      groupIds.forEach(id => {
        state.groupIdMap[id] = groupMap[id] ?? null
        delete state.pendingGroupsMap[id]
      })
    },
    markPendingGroups: function(state, groupIds) {
      groupIds.forEach(id => { state.pendingGroupsMap[id] = true })
    },
    clearPendingGroups : function(state, groupIds) {
      groupIds.forEach(id => { delete state.pendingGroupsMap[id] })
    }
  },
  actions: {
    /*
    findGroupsByCandidates: function(ctx, params) {
      if (params.idIn.length > 0) {
        const idIn = params.idIn.join(',')
        return AdminService.findGroups({ idIn: idIn }).then(groups => {
          ctx.commit('concatCandidateGroups', groups)
          ctx.commit('concatSearchGroups', groups)
        })
      }
    },
    findGroups: function(ctx, params) {
      if (ctx.state.listCandidates.length > 0) {
        const fn = params.filter.toLowerCase()
        const groups = ctx.state.listCandidates.filter(u => {
          return u.id.toLowerCase() === fn ||
          (u.firstName && u.firstName.toLowerCase().includes(fn)) ||
          (u.lastName && u.lastName.toLowerCase().includes(fn))
        })
        ctx.commit('setSearchGroups', groups)
        return Promise.resolve()
      } else {
        const firstNameLike = { firstNameLike: '*' + params.filter + '*', maxResults: params.maxResults, likePatternIgnoreCase: params.likePatternIgnoreCase }
        const lastNameLike = { lastNameLike: '*' + params.filter + '*', maxResults: params.maxResults, likePatternIgnoreCase: params.likePatternIgnoreCase }
        const id = { id: params.filter }
        return Promise.all([AdminService.findGroups(firstNameLike), AdminService.findGroups(lastNameLike), AdminService.findGroups(id)])
        .then(groups => {
          groups = groups[0].concat(groups[1]).concat(groups[2])
          ctx.commit('setSearchGroups', groups)
        })
      }
    },*/
    /**
     * Fetch groups by an array of groupIds and return a map groupId -> group object
     */
    fetchGroupsByIds: function(ctx, groupIds) {
      if (!groupIds || groupIds.length === 0) return Promise.resolve({})
      return AdminService.findGroups({ idIn: groupIds.join(',') }).then(groups => {
        // Build a map: groupId -> group
        const groupMap = {}
        groups.forEach(u => { groupMap[u.id] = u })
        return groupMap
      })
    },
    addGroupsByIds: async function(ctx, groupIds) {
      const missingIds = [...new Set(groupIds)].filter(
        id => id 
        && !Object.hasOwn(ctx.state.groupIdMap, id) 
        && !ctx.state.pendingGroupsMap[id])
      
      if (missingIds.length === 0) return
      
      ctx.commit('markPendingGroups', missingIds)
      
      try {
        const groupNamesMap = await ctx.dispatch('fetchGroupsByIds', missingIds)
        ctx.commit('addGroupDisplayNames', { groupIds: missingIds, groupMap: groupNamesMap })
      }
      catch (error) {
        ctx.commit('clearPendingGroups', missingIds)
        console.error('Groups could not be loaded: ', error)
      }
    },
  }
}

export default GroupStore
