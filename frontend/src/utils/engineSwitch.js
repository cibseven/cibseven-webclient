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

// The page opened after the user switches engines in the header (setting engineSwitch.navigation).
// A route record says how its page carries over through meta.engineSwitch: 'keep' for a page whose
// route params are no ids of engine objects, or the location of the page to fall back to, such as
// its list. Without a rule, a page without params is kept and any other opens the start page.

export const START_PAGE = '/seven/auth/start-configurable'

// The only query parameters that carry over: view settings that mean the same on every engine. All others
// may hold ids or names of objects of the previous engine, or its token, so they are dropped
const KEPT_QUERY = ['tab', 'onlyActive', 'selectedOperation']

function hasParams(route) {
  return Object.values(route.params || {}).some(value => Array.isArray(value) ? value.length > 0 : !!value)
}

function keptQuery(query = {}) {
  return Object.fromEntries(Object.entries(query).filter(([key]) => KEPT_QUERY.includes(key)))
}

function pageAfterSwitch(router, route) {
  if (!route?.path?.startsWith('/seven/auth/')) return START_PAGE
  const rule = route.meta?.engineSwitch
  if (rule === 'keep' || (!rule && !hasParams(route))) {
    return router.resolve({ path: route.path, query: keptQuery(route.query) }).fullPath
  }
  return rule ? router.resolve(rule).fullPath : START_PAGE
}

/**
 * @param {object} router - The application's router
 * @param {object} route - The current route
 * @param {string} [navigation] - engineSwitchNavigation from the configuration: 'keep' (default) or 'start'
 * @returns {string} The path, with query, to open on the other engine
 */
export function engineSwitchTarget(router, route, navigation) {
  if (navigation === 'start' || !router || !route) return START_PAGE
  // On the login page the user is on the way to nextUrl; it carries over like the page itself
  if (route.name === 'login') {
    const nextUrl = route.query?.nextUrl
    return nextUrl ? pageAfterSwitch(router, router.resolve(nextUrl)) : START_PAGE
  }
  return pageAfterSwitch(router, route)
}
