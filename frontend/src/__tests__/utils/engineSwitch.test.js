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
import { describe, it, expect } from 'vitest'
import { appRoutes, createAppRouter } from '@/router.js'
import { engineSwitchTarget, START_PAGE } from '@/utils/engineSwitch.js'

const router = createAppRouter(appRoutes)
const targetOf = (path, navigation) => engineSwitchTarget(router, router.resolve(path), navigation)

describe('engineSwitchTarget', () => {

  it.each([
    // pages without ids of engine objects stay
    ['/seven/auth/start', '/seven/auth/start'],
    ['/seven/auth/processes/list', '/seven/auth/processes/list'],
    ['/seven/auth/decisions/list', '/seven/auth/decisions/list'],
    ['/seven/auth/human-tasks', '/seven/auth/human-tasks'],
    ['/seven/auth/admin/users', '/seven/auth/admin/users'],
    ['/seven/auth/admin/system/execution-metrics', '/seven/auth/admin/system/execution-metrics'],
    ['/seven/auth/modeler', '/seven/auth/modeler'],
    // the modeler's diagrams and the authorization types are the same on every engine
    ['/seven/auth/modeler/d-1', '/seven/auth/modeler/d-1'],
    ['/seven/auth/admin/authorizations/0/application', '/seven/auth/admin/authorizations/0/application'],
    // pages of an object of the previous engine fall back to their list
    ['/seven/auth/tasks/f-1/t-1', '/seven/auth/tasks'],
    ['/seven/auth/tasks/f-1', '/seven/auth/tasks'],
    ['/seven/auth/task/t-1', '/seven/auth/tasks'],
    ['/seven/auth/process/invoice/2/i-1', '/seven/auth/processes/list'],
    ['/seven/auth/processes/definition/pd-1', '/seven/auth/processes/list'],
    ['/seven/auth/processes/instance/i-1', '/seven/auth/processes/list'],
    ['/seven/auth/decision/dish/1/di-1', '/seven/auth/decisions/list'],
    ['/seven/auth/decision/dish', '/seven/auth/decisions/list'],
    ['/seven/auth/deployments/dep-1', '/seven/auth/deployments'],
    ['/seven/auth/admin/user/demo/groups', '/seven/auth/admin/users'],
    ['/seven/auth/admin/group/sales', '/seven/auth/admin/groups'],
    ['/seven/auth/admin/tenant/t1', '/seven/auth/admin/tenants'],
    // other pages with params open the start page
    ['/seven/auth/account/demo', START_PAGE],
    // pages outside the authenticated area
    ['/seven/not-found', START_PAGE],
  ])('takes %s to %s', (from, to) => {
    expect(targetOf(from)).toBe(to)
  })

  it('keeps the view settings of a page but drops every other query parameter', () => {
    expect(targetOf('/seven/auth/processes/list?tab=active&onlyActive=false&id=x&instanceId=i-1&tenantId=t1'))
      .toBe('/seven/auth/processes/list?tab=active&onlyActive=false')
    expect(targetOf('/seven/auth/batches?selectedOperation=modification&q=%5B%5D'))
      .toBe('/seven/auth/batches?selectedOperation=modification')
    expect(targetOf('/seven/auth/start?errorType=notFoundInstanceId&refPath=%2Fx')).toBe('/seven/auth/start')
    expect(targetOf('/seven/auth/batches?id=b-1&type=history')).toBe('/seven/auth/batches')
  })

  it('drops a token in the address, which belongs to the previous engine', () => {
    expect(targetOf('/seven/auth/human-tasks?token=old')).toBe('/seven/auth/human-tasks')
  })

  it('drops the definitions of the previous engine that the modeler or the start of a process opens', () => {
    expect(targetOf('/seven/auth/modeler?processId=invoice%3A2%3Aabc&type=bpmn')).toBe('/seven/auth/modeler')
    expect(targetOf('/seven/auth/start-process?key=invoice')).toBe('/seven/auth/start-process')
  })

  it('always opens the start page when the setting says start', () => {
    expect(targetOf('/seven/auth/processes/list', 'start')).toBe(START_PAGE)
  })

  it('takes the page the login page leads to', () => {
    const login = router.resolve({ name: 'login', query: { nextUrl: '/seven/auth/process/invoice/2' } })
    expect(engineSwitchTarget(router, login)).toBe('/seven/auth/processes/list')
    expect(engineSwitchTarget(router, router.resolve({ name: 'login', query: { nextUrl: '/seven/auth/human-tasks' } })))
      .toBe('/seven/auth/human-tasks')
    expect(engineSwitchTarget(router, router.resolve({ name: 'login' }))).toBe(START_PAGE)
  })

  it('opens the start page without a router or a route', () => {
    expect(engineSwitchTarget(null, null)).toBe(START_PAGE)
  })
})
