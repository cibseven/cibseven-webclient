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
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { shallowMount } from '@vue/test-utils'
import CibSeven from '@/components/CibSeven.vue'
import { AdminService } from '@/services.js'
import { createI18n } from 'vue-i18n'
import enMessages from '@/assets/translations_en.json'

// Mock services
vi.mock('@/services.js', () => ({
  EngineService: {
    getEngines: vi.fn(() => Promise.resolve([{ name: 'default' }]))
  },
  AdminService: { findUsers: vi.fn() }
}))

describe('CibSeven.vue', () => {
  // Contributions to the banner slot (the enterprise edition's system notifications) are for
  // logged-in users only and sit between the header and the main area
  describe('app banner slot', () => {
    const mountShell = (user) => shallowMount(CibSeven, {
      global: {
        mocks: {
          user, header: 'false', $t: key => key, $route: { path: '/seven/auth/start', name: 'start', meta: {} },
          config: { permissions: {}, layout: {}, supportedLanguages: [] },
          $store: { state: { process: { list: [] } }, getters: {}, dispatch: vi.fn(() => Promise.resolve()) }
        },
        provide: { isMobile: false },
        stubs: { 'router-view': true, 'b-modal': true, PluginSlot: { name: 'PluginSlot', template: '<div class="plugin-slot"></div>', props: ['name', 'params'] } }
      }
    })

    it('offers the app-banner slot to a logged-in user, before the main area', () => {
      const wrapper = mountShell({ id: 'demo' })

      const slot = wrapper.findComponent({ name: 'PluginSlot' })
      expect(slot.exists()).toBe(true)
      expect(slot.props('name')).toBe('app-banner')
      expect(slot.props('params')).toEqual({ user: { id: 'demo' } })
      // the banner comes first, so it pushes the page down instead of covering it
      const html = wrapper.html()
      expect(html.indexOf('plugin-slot')).toBeLessThan(html.indexOf('<main'))
    })

    it('offers no banner without a logged-in user', () => {
      expect(mountShell(null).findComponent({ name: 'PluginSlot' }).exists()).toBe(false)
    })
  })

  // The theme's icon is always used. On the start, account and sign-in pages it comes with the logo text
  // (navigation.logoText); elsewhere it stands alone beside the page title
  describe('brand', () => {
    const mountBrand = (routeName, { matched = [], productNamePageTitle, messages = { 'navigation.logoText': 'ACME Flow' } } = {}) => shallowMount(CibSeven, {
      global: {
        mocks: {
          user: { id: 'demo' }, header: 'true', logoPath: 'themes/acme/logo.svg',
          $t: key => messages[key] ?? key, $te: key => key in messages,
          $route: { path: '/seven/auth/x', name: routeName, meta: { title: 'page.title' }, matched },
          config: { permissions: {}, layout: {}, supportedLanguages: [], productNamePageTitle },
          $store: { state: { process: { list: [] } }, getters: {}, dispatch: vi.fn(() => Promise.resolve()) }
        },
        provide: { isMobile: false },
        stubs: {
          'router-view': true, 'b-modal': true, PluginSlot: true,
          CIBHeaderFlow: { template: '<header><slot></slot></header>' },
          'b-navbar-brand': { template: '<a class="brand"><slot></slot></a>' }
        }
      }
    })

    it.each(['start', 'account', 'login', 'loggedOut', 'setup'])('shows the icon with the logo text on the %s page', (routeName) => {
      const wrapper = mountBrand(routeName)

      const brand = wrapper.find('.brand')
      expect(brand.findAll('img')).toHaveLength(1)
      expect(brand.find('img').attributes('src')).toBe('themes/acme/logo.svg')
      expect(brand.text()).toBe('ACME Flow')
    })

    it('shows the icon with the logo text on every tab of the account page', () => {
      const matched = [{ name: 'seven' }, { name: 'auth' }, { name: 'account' }, { name: 'accountPreferences' }]
      expect(mountBrand('accountPreferences', { matched }).find('.brand').text()).toBe('ACME Flow')
    })

    it.each(['tasklist', 'adminUser'])('shows just the icon, without the logo text, on the %s page', (routeName) => {
      const brand = mountBrand(routeName).find('.brand')

      expect(brand.find('img').attributes('src')).toBe('themes/acme/logo.svg')
      expect(brand.find('span').exists()).toBe(false)
      expect(brand.text()).toBe('')
    })

    // The global cib-brand classes carry the design (Segoe UI, 22px, regular, dark name; 23.75px icon), as EE renders
    // this template from its own component, where scoped styles would not apply
    it('styles the brand through its global classes, not inline', () => {
      const brand = mountBrand('start').find('.brand')

      expect(brand.classes()).toContain('cib-brand')
      expect(brand.find('img').classes()).toEqual(['cib-brand-icon'])
      expect(brand.find('span').classes()).toContain('cib-brand-name')
      expect(brand.find('img').attributes('style')).toBeUndefined()
      expect(brand.find('span').attributes('style')).toBeUndefined()
    })

    // .cib-brand-with-name lets the brand shrink; text-truncate ends the name in an ellipsis
    it('ends a logo text too long for the header in an ellipsis', () => {
      const brand = mountBrand('start', { messages: { 'navigation.logoText': 'Acme Process Automation Platform' } }).find('.brand')

      expect(brand.classes()).toContain('cib-brand-with-name')
      expect(brand.find('span').classes()).toContain('text-truncate')
    })

    // The gap to the icon (0.75rem) and the 1px lift are global CSS of these classes, so a utility margin must not
    // add to the gap, and EE, which renders this template, gets both
    it('sets the name apart from the icon and lifts it through its class, not a spacing utility', () => {
      const name = mountBrand('start').find('.brand span')
      expect(name.classes()).toContain('cib-brand-name')
      expect(name.classes().filter(c => /^m[se]?-\d$/.test(c))).toEqual([])
    })

    it('lifts the page title through its class', () => {
      const title = mountBrand('tasklist').find('h1')
      expect(title.text()).toBe('page.title')
      expect(title.classes()).toContain('cib-page-title')
    })

    it('keeps the icon-only brand from shrinking beside the page title', () => {
      expect(mountBrand('tasklist').find('.brand').classes()).not.toContain('cib-brand-with-name')
    })

    it('takes the text from navigation.logoText, not from productNamePageTitle', () => {
      const brand = mountBrand('start', { productNamePageTitle: 'Configured Name', messages: { 'navigation.logoText': 'ACME' } }).find('.brand')
      expect(brand.text()).toBe('ACME')
    })

    // A theme whose logo already shows the name switches the text off, so the name does not appear twice
    it.each(['start', 'account', 'login'])('shows just the icon on the %s page when navigation.logoText is empty', (routeName) => {
      const brand = mountBrand(routeName, { productNamePageTitle: 'ACME Flow', messages: { 'navigation.logoText': '' } }).find('.brand')

      expect(brand.find('img').attributes('src')).toBe('themes/acme/logo.svg')
      expect(brand.find('span').exists()).toBe(false)
      expect(brand.classes()).not.toContain('cib-brand-with-name')
    })

    // vue-i18n has no fallback language here and returns a missing key as it is: "navigation.logoText" must
    // not end up beside the logo in a language without the key, which shows the icon alone
    it.each(['start', 'login'])('shows just the icon on the %s page in a language without navigation.logoText', (routeName) => {
      const brand = mountBrand(routeName, { productNamePageTitle: 'ACME Flow', messages: { 'login.productName': 'ACME' } }).find('.brand')

      expect(brand.find('span').exists()).toBe(false)
      expect(brand.text()).toBe('')
    })

    it('still names the product in the label of the link when the text is switched off', () => {
      const wrapper = mountBrand('start', { productNamePageTitle: 'ACME Flow', messages: { 'navigation.logoText': '' } })

      expect(wrapper.vm.brandLabel).toBe('ACME Flow - navigation.home')
    })

    // With the real translations: the key follows login.productName (a theme's own product name included),
    // and an empty string from a theme's translations really is empty, not the key
    describe('navigation.logoText in the translations', () => {
      const translate = (themeMessages = {}) => {
        const i18n = createI18n({ legacy: false, locale: 'en', missingWarn: false, fallbackWarn: false, messages: { en: enMessages } })
        i18n.global.mergeLocaleMessage('en', themeMessages)
        return i18n.global.t('navigation.logoText')
      }

      it('is the product name by default', () => {
        expect(translate()).toBe('CIB seven')
      })

      it("follows a theme's own product name", () => {
        expect(translate({ login: { productName: 'ACME Flow' } })).toBe('ACME Flow')
      })

      it('is empty when a theme sets it to an empty string', () => {
        expect(translate({ navigation: { logoText: '' } })).toBe('')
      })
    })

    it('sets the page title as an h4 beside the icon', () => {
      const title = mountBrand('tasklist').find('h1')

      expect(title.text()).toBe('page.title')
      expect(title.classes()).toContain('h4')
      expect(title.classes()).not.toContain('h3')
    })
  })

  describe('admin menu', () => {
    const adminItems = (adminPluginEntries) => {
      const context = {
        permissionsTaskList: false, permissionsCockpit: false, permissionsModeler: false, startableProcesses: null,
        permissionsUsers: true, permissionsUsersManagement: true, permissionsGroupsManagement: false,
        permissionsTenantsManagement: false, permissionsAuthorizationsManagement: false, permissionsSystemManagement: false,
        adminPluginEntries
      }
      return CibSeven.computed.menuItems.call(context).find(group => group.id === 'admin').items
    }

    // Contributed areas (the enterprise edition's notifications) follow the built-in ones
    it('appends the contributed admin entries after the built-in ones', () => {
      const items = adminItems([{
        id: 'notifications', text: 'admin.notifications.title', tooltip: 'admin.notifications.tooltip',
        to: '/seven/auth/admin/notifications'
      }])

      expect(items.at(-2)).toEqual({ divider: true })
      expect(items.at(-1)).toEqual({
        pluginEntry: true,
        to: '/seven/auth/admin/notifications',
        active: ['seven/auth/admin/notifications'],
        icon: undefined,
        tileImage: undefined,
        tooltip: 'admin.notifications.tooltip',
        title: 'admin.notifications.title'
      })
    })

    it('uses the title as tooltip and keeps given active paths', () => {
      const items = adminItems([{
        id: 'reports', text: 'admin.reports.title', to: '/seven/auth/admin/reports', active: ['seven/auth/admin/report']
      }])

      expect(items.at(-1)).toMatchObject({ tooltip: 'admin.reports.title', active: ['seven/auth/admin/report'] })
    })

    it('adds nothing when no entry is contributed', () => {
      expect(adminItems([]).some(item => item.pluginEntry)).toBe(false)
    })
  })

  // Focused on load for screen readers, but a ring nobody asked for looks like a glitch
  describe('focusBrandLink', () => {
    const shell = (brandLink, headerFlow = {}) => ({ $refs: { headerFlow, brandHome: { $refs: { brandLink } } } })
    const link = () => {
      const a = document.createElement('a')
      a.href = '#/seven/auth/start'
      document.body.appendChild(a)
      return a
    }

    it('focuses the brand link without its ring', () => {
      const brandLink = link()

      CibSeven.methods.focusBrandLink.call(shell(brandLink))

      expect(document.activeElement).toBe(brandLink)
      expect(brandLink.classList.contains('initial-focus')).toBe(true)
      brandLink.remove()
    })

    it('gives the ring back with the first key press', () => {
      const brandLink = link()
      CibSeven.methods.focusBrandLink.call(shell(brandLink))

      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab' }))

      expect(brandLink.classList.contains('initial-focus')).toBe(false)
      brandLink.remove()
    })

    it('does nothing without the header', () => {
      const brandLink = link()

      CibSeven.methods.focusBrandLink.call(shell(brandLink, null))

      expect(document.activeElement).not.toBe(brandLink)
      expect(brandLink.classList.contains('initial-focus')).toBe(false)
      brandLink.remove()
    })
  })

  describe('Methods', () => {
    it('should filter navbar menus based on show and drop empty tools', () => {
      const items = [
        { id: 'tasks', show: true, items: [{ title: 'a', to: '/a' }] },
        { id: 'data', show: false, items: [] },
        { id: 'admin', show: true, items: [{ title: 'b', to: '/b', show: false }] },
        { id: 'builder', show: true, items: [{ divider: true }, { title: 'c', to: '/c' }, { divider: true }] }
      ]

      const result = CibSeven.methods.getVisibleMenuItems(items)
      expect(result.map(t => t.id)).toEqual(['tasks', 'builder'])
      expect(result[1].items).toEqual([{ title: 'c', to: '/c' }])
    })

    it('should collapse consecutive and trailing dividers', () => {
      const items = [{
        id: 'cockpit',
        show: true,
        items: [
          { divider: true },
          { title: 'a', to: '/a' },
          { divider: true },
          { divider: true },
          { title: 'b', to: '/b' },
          { divider: true }
        ]
      }]
      const result = CibSeven.methods.getVisibleMenuItems(items)
      expect(result[0].items).toEqual([
        { title: 'a', to: '/a' },
        { divider: true },
        { title: 'b', to: '/b' }
      ])
    })

    it('should resolve tool default route from defaultTo or first item', () => {
      expect(CibSeven.methods.getToolDefaultTo({ defaultTo: '/seven/auth/tasks', items: [] }))
        .toBe('/seven/auth/tasks')
      expect(CibSeven.methods.getToolDefaultTo({
        items: [{ divider: true }, { to: '/seven/auth/admin/users' }]
      })).toBe('/seven/auth/admin/users')
    })

    it('should treat a tool as active when the route matches one of its hubRouteNames', () => {
      const tool = { startTo: { name: 'usersManagement' }, hubRouteNames: ['accessManagement'], items: [] }

      expect(CibSeven.methods.isToolActive.call({ $route: { name: 'accessManagement' } }, tool)).toBe(true)
      expect(CibSeven.methods.isToolActive.call({ $route: { name: 'usersManagement' } }, tool)).toBe(true)
      expect(CibSeven.methods.isToolActive.call({ $route: { name: 'adminUsers' } }, tool)).toBe(false)
    })

    it('should check if menu item is active based on route path', () => {
      const mockThis = {
        $route: { path: '/seven/auth/tasks/123' }
      }

      const activeItem = { active: ['seven/auth/tasks'], to: '/seven/auth/tasks' }
      const inactiveItem = { active: ['seven/auth/processes'], to: '/seven/auth/processes' }
      const noActiveItem = { to: '/seven/auth/admin' }

      expect(CibSeven.methods.isMenuItemActive.call(mockThis, activeItem)).toBe(true)
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, inactiveItem)).toBe(false)
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, noActiveItem)).toBe(false)
    })

    it('should not match a hyphenated sibling route sharing the same prefix', () => {
      const mockThis = {
        $route: { path: '/seven/auth/tasks-home' }
      }
      const tasklistItem = { active: ['seven/auth/tasks'] }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, tasklistItem)).toBe(false)
    })

    // Contributed entries may give paths with a leading slash (ADMIN_ENTRY_SLOT `active`)
    it('should treat a leading slash in an active entry as optional', () => {
      const mockThis = { $route: { path: '/seven/auth/admin/ee-area/1' } }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, { active: ['/seven/auth/admin/ee-area'] })).toBe(true)
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, { active: ['/seven/auth/admin/ee-area/1'], activeExact: true })).toBe(true)
    })

    it('should match activeExact entries on whole segments only', () => {
      const mockThis = { $route: { path: '/seven/auth/my-batches' } }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, { active: ['batches'], activeExact: true })).toBe(false)
      mockThis.$route.path = '/seven/auth/batches'
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, { active: ['batches'], activeExact: true })).toBe(true)
    })

    it('should match plural resource list pages via their explicit active pattern', () => {
      const mockThis = {
        $route: { path: '/seven/auth/admin/users' }
      }
      const usersItem = { active: ['seven/auth/admin/users', 'seven/auth/admin/user/', 'seven/auth/admin/create-user'] }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, usersItem)).toBe(true)

      mockThis.$route.path = '/seven/auth/admin/groups'
      const groupsItem = { active: ['seven/auth/admin/groups', 'seven/auth/admin/group/', 'seven/auth/admin/create-group'] }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, groupsItem)).toBe(true)
    })

    it('should not match a plural list page from its singular prefix alone', () => {
      const mockThis = {
        $route: { path: '/seven/auth/admin/tenants' }
      }
      const tenantItem = { active: ['seven/auth/admin/tenant'] }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, tenantItem)).toBe(false)
    })

    it('should match a singular detail page via a trailing-slash active pattern', () => {
      const mockThis = {
        $route: { path: '/seven/auth/admin/user/42' }
      }
      const userItem = { active: ['seven/auth/admin/users', 'seven/auth/admin/user/', 'seven/auth/admin/create-user'] }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, userItem)).toBe(true)
    })

    it('should match via routeName/activeRouteNames when present, ignoring path entirely', () => {
      const usersItem = { routeName: 'adminUsers', activeRouteNames: ['adminUser', 'createUser'], active: ['seven/auth/admin/does-not-matter'] }

      // Matches its own list-page routeName directly, with no duplicate entry needed in activeRouteNames
      expect(CibSeven.methods.isMenuItemActive.call({ $route: { name: 'adminUsers', path: '/seven/auth/admin/users' } }, usersItem)).toBe(true)
      // Matches sibling detail/create routes via activeRouteNames
      expect(CibSeven.methods.isMenuItemActive.call({ $route: { name: 'adminUser', path: '/seven/auth/admin/user/42' } }, usersItem)).toBe(true)
      // A different item's route name matches neither
      expect(CibSeven.methods.isMenuItemActive.call({ $route: { name: 'adminGroups', path: '/seven/auth/admin/groups' } }, usersItem)).toBe(false)
    })

    // The tabs of a detail page are its child routes, so the page's name is only among the matched records
    it('should match the page a tab belongs to via routeName/activeRouteNames', () => {
      const usersItem = { routeName: 'adminUsers', activeRouteNames: ['adminUser', 'createUser'] }
      const $route = { name: 'adminUserGroups', path: '/seven/auth/admin/user/42/groups', matched: [{ name: 'auth' }, { name: 'admin' }, { name: 'adminUser' }, { name: 'adminUserGroups' }] }
      expect(CibSeven.methods.isMenuItemActive.call({ $route }, usersItem)).toBe(true)
      expect(CibSeven.methods.isMenuItemActive.call({ $route }, { routeName: 'adminGroups', activeRouteNames: ['adminGroup'] })).toBe(false)
    })

    it('should not mark an item with only activeRouteNames active on a route without a name', () => {
      const item = { activeRouteNames: ['eeArea'] }
      expect(CibSeven.methods.isMenuItemActive.call({ $route: { name: undefined, path: '/seven/auth/somewhere' } }, item)).toBe(false)
      expect(CibSeven.methods.isMenuItemActive.call({ $route: { name: 'eeArea', path: '/seven/auth/ee' } }, item)).toBe(true)
    })

    it('should match nested detail pages under a trailing-slash active pattern', () => {
      const mockThis = {
        $route: { path: '/seven/auth/process/myKey/1/inst1' }
      }
      const processItem = { active: ['seven/auth/process/'] }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, processItem)).toBe(true)
    })

    it('should check exact match when activeExact is true', () => {
      const mockThis = {
        $route: { path: '/seven/auth/admin' }
      }

      const exactItem = { active: ['seven/auth/admin'], activeExact: true }
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, exactItem)).toBe(true)

      mockThis.$route.path = '/seven/auth/admin/users'
      expect(CibSeven.methods.isMenuItemActive.call(mockThis, exactItem)).toBe(false)
    })

    // The logged-out page does the logout: the header's logout only hands over to it
    describe('logout', () => {
      it('should hand over to the logged-out page', () => {
        const push = vi.fn()

        CibSeven.methods.logout.call({ $router: { push } })

        expect(push).toHaveBeenCalledWith({ name: 'loggedOut' })
      })
    })
  })

  describe('Computed Properties', () => {
    // Used as the logo's aria-label and tooltip
    it('labels the logo with the product name and where it leads', () => {
      expect(CibSeven.computed.brandLabel.call({ productName: 'CIB seven', $t: key => key })).toBe('CIB seven - navigation.home')
    })

    it('should generate helpMenuItems with configured links', () => {
      const mockThis = {
        $root: {
          user: { id: '1' },
          config: {
            flowLinkHelp: 'https://help.example.com',
            flowLinkAccessibility: 'https://accessibility.example.com',
            layout: { showSupportInfo: false }
          }
        }
      }

      const items = CibSeven.computed.helpMenuItems.call(mockThis)
      expect(items.length).toBeGreaterThan(0)
      expect(items.some(item => item.href === 'https://help.example.com')).toBe(true)
    })

    it('should expose id-keyed navbar menus with no CE-native data group', () => {
      const mockThis = {
        permissionsTaskList: true,
        permissionsCockpit: true,
        permissionsModeler: true,
        permissionsUsers: true,
        permissionsUsersManagement: true,
        permissionsGroupsManagement: false,
        permissionsTenantsManagement: false,
        permissionsAuthorizationsManagement: false,
        permissionsSystemManagement: true,
        startableProcesses: true
      }
      const menus = CibSeven.computed.menuItems.call(mockThis)
      expect(menus.map(m => m.id)).toEqual(['tasks', 'cockpit', 'builder', 'admin'])
      expect(menus.find(m => m.id === 'builder').title).toBe('start.builder.title')
      expect(menus.find(m => m.id === 'cockpit').items.some(i => i.divider)).toBe(true)
    })
  })

  describe('Header navigation model', () => {
    const t = key => `t:${key}`
    const route = (name = 'tasklist', path = '/seven/auth/tasks') => ({ name, path })
    const shell = (overrides = {}) => {
      const vm = {
        $t: t,
        $route: route(),
        $root: { user: { id: 'ada' }, config: { layout: { showFeedbackButton: true, showInfoAndHelp: true, showUserSettings: true } } },
        permissionsUserProfile: true,
        accountUserId: 'ada',
        accountUser: { id: 'ada', firstName: 'Ada' },
        helpMenuItems: [
          { type: 'link', href: 'https://help', title: 'help.title', tooltip: 'help.tooltip' },
          { type: 'button', ref: 'about', title: 'about.title', tooltip: 'about.tooltip' }
        ],
        ...overrides
      }
      vm.isMenuItemActive = item => CibSeven.methods.isMenuItemActive.call(vm, item)
      vm.isToolActive = tool => CibSeven.methods.isToolActive.call(vm, tool)
      vm.getToolDefaultTo = tool => CibSeven.methods.getToolDefaultTo.call(vm, tool)
      Object.defineProperty(vm, 'accountMenuUserId', { get: () => CibSeven.computed.accountMenuUserId.call(vm), configurable: true })
      return vm
    }
    const tasksTool = {
      id: 'tasks', title: 'start.tasks.title', icon: 'mdi-clipboard-text-outline', defaultTo: '/seven/auth/tasks',
      startTo: { name: 'tasksHome' },
      items: [
        { to: '/seven/auth/tasks', active: ['seven/auth/tasks'], title: 'start.taskList.title' },
        { divider: true },
        { to: '/seven/auth/start-process', active: ['seven/auth/start-process'], title: 'start.startProcess.title', tooltip: 'start.startProcess.tooltip' }
      ]
    }
    const builderTool = {
      id: 'builder', title: 'start.builder.title', icon: 'mdi-tools', defaultTo: { name: 'builderHome' },
      startTo: { name: 'builderHome' }, collapseSingle: true,
      items: [{ to: '/seven/auth/modeler', active: ['seven/auth/modeler'], title: 'start.modeler.title' }]
    }

    it('turns the catalog into clusters: icon to the section, title to its overview, items in sections', () => {
      const [tasks] = CibSeven.computed.navClusters.call(shell({ computedMenuItems: [tasksTool] }))

      expect(tasks).toMatchObject({ id: 'tasks', label: 't:start.tasks.title', to: '/seven/auth/tasks', titleTo: { name: 'tasksHome' }, active: true })
      expect(tasks.sections.map(section => section.map(item => item.label))).toEqual([['t:start.taskList.title'], ['t:start.startProcess.title']])
      expect(tasks.sections[0][0]).toMatchObject({ active: true, tooltip: 't:start.taskList.title' })
      expect(tasks.sections[1][0]).toMatchObject({ active: false, tooltip: 't:start.startProcess.tooltip' })
    })

    it('sends the icon of a section with a single tool straight to it, and its menu title to the overview page', () => {
      const [single] = CibSeven.computed.navClusters.call(shell({ computedMenuItems: [builderTool] }))
      expect(single).toMatchObject({ to: '/seven/auth/modeler', titleTo: { name: 'builderHome' } })

      const twoTools = { ...builderTool, items: [...builderTool.items, { to: '/seven/auth/forms', title: 'forms' }] }
      const [hub] = CibSeven.computed.navClusters.call(shell({ computedMenuItems: [twoTools] }))
      expect(hub).toMatchObject({ to: { name: 'builderHome' }, titleTo: { name: 'builderHome' } })
    })

    it('offers feedback as an action and help as a menu of links and dialogs', () => {
      const [feedback, help] = CibSeven.computed.utilityClusters.call(shell())

      expect(feedback).toMatchObject({ id: 'feedback', modal: 'report' })
      expect(feedback.sections).toBeUndefined()
      expect(help.sections[0]).toEqual([
        { key: 'https://help', label: 't:help.title', tooltip: 't:help.tooltip', href: 'https://help', external: true, modal: undefined },
        { key: 'about', label: 't:about.title', tooltip: 't:about.tooltip', href: undefined, external: false, modal: 'about' }
      ])
    })

    it('leaves out feedback and help when switched off', () => {
      const vm = shell()
      vm.$root.config.layout = { showFeedbackButton: false, showInfoAndHelp: false }
      expect(CibSeven.computed.utilityClusters.call(vm)).toEqual([])
    })

    it('lists every tab of the account page when user settings are shown, marking the open one', () => {
      const vm = shell({ $route: route('accountGroups', '/seven/auth/account/ada/groups') })
      const items = CibSeven.computed.userMenuItems.call(vm)

      expect(items.map(i => i.key)).toEqual(['profile', 'groups', 'tenants', 'preferences'])
      expect(items[0]).toEqual({
        key: 'profile', label: 't:start.account.profile.title', tooltip: 't:start.account.profile.tooltip',
        to: { name: 'accountProfile', params: { userId: 'ada' } }, active: false
      })
      expect(items.filter(i => i.active).map(i => i.key)).toEqual(['groups'])
      expect(items[1].tooltip).toBe('t:admin.users.groups')

      vm.permissionsUserProfile = false
      expect(CibSeven.computed.userMenuItems.call(vm)).toEqual([])
    })

    it('marks the entry of the open tab, and nothing elsewhere', () => {
      const onAccount = CibSeven.computed.userMenuItems.call(shell({ $route: route('accountPreferences', '/seven/auth/account/ada/preferences') }))
      expect(onAccount.filter(i => i.active).map(i => i.key)).toEqual(['preferences'])

      const elsewhere = CibSeven.computed.userMenuItems.call(shell())
      expect(elsewhere.some(i => i.active)).toBe(false)
    })

    // Same condition as the account page's own "Change password" tab
    it('offers the password change only when users may edit and change passwords', () => {
      const vm = shell()
      vm.$root.config.userEditable = true
      vm.$root.config.userPasswordChangeEnabled = true
      expect(CibSeven.computed.userMenuItems.call(vm).map(i => i.key)).toContain('password')

      vm.$root.config.userPasswordChangeEnabled = false
      expect(CibSeven.computed.userMenuItems.call(vm).map(i => i.key)).not.toContain('password')
    })

    // Like the account page, which hides the other tabs of a user without details (e.g. from SSO, or who may
    // not read their own details); the menu must not offer them either
    it('offers only the preferences of a user the engine has no details of', () => {
      const vm = shell({ accountUser: { id: 'ada', noInfo: true } })
      vm.$root.config.userEditable = true
      vm.$root.config.userPasswordChangeEnabled = true
      expect(CibSeven.computed.userMenuItems.call(vm).map(i => i.key)).toEqual(['preferences'])
    })

    // Not yet loaded, or loaded for the user signed in before
    it('offers only the preferences until the details of the signed-in user are loaded', () => {
      expect(CibSeven.computed.userMenuItems.call(shell({ accountUserId: null, accountUser: null })).map(i => i.key)).toEqual(['preferences'])
      expect(CibSeven.computed.userMenuItems.call(shell({ accountUserId: 'ada', accountUser: null })).map(i => i.key)).toEqual(['preferences'])
      expect(CibSeven.computed.userMenuItems.call(shell({ accountUserId: 'bob', accountUser: { id: 'bob' } })).map(i => i.key)).toEqual(['preferences'])
    })

    // The page opens the first tab it shows, so the avatar's link needs no details
    it('leads the avatar to the account page of the signed-in user', () => {
      expect(CibSeven.computed.userMenuTo.call(shell())).toEqual({ name: 'account', params: { userId: 'ada' } })
      expect(CibSeven.computed.userMenuTo.call(shell({ permissionsUserProfile: false }))).toBeNull()
    })

    // The menu and the page read one list of tabs, where an extension registers its own
    it('offers a tab an extension registered, under its condition', async () => {
      const { registerProfileTab, resetProfileTabs } = await import('@/components/admin/profileTabs.js')
      try {
        registerProfileTab('user', { id: 'extra', label: 'extra.title', component: {}, show: ({ user }) => !user.noInfo }, { before: 'preferences' })
        expect(CibSeven.computed.userMenuItems.call(shell()).map(i => i.key)).toEqual(['profile', 'groups', 'tenants', 'extra', 'preferences'])
        expect(CibSeven.computed.userMenuItems.call(shell()).find(i => i.key === 'extra')).toMatchObject({
          label: 't:extra.title', tooltip: 't:extra.title', to: { name: 'accountExtra', params: { userId: 'ada' } }
        })
        expect(CibSeven.computed.userMenuItems.call(shell({ accountUser: { id: 'ada', noInfo: true } })).map(i => i.key)).toEqual(['preferences'])
      } finally {
        resetProfileTabs()
      }
    })

    // e.g. a tab offered only to authorization admins
    it('lets a tab check a permission, as on the page', async () => {
      const { registerProfileTab, resetProfileTabs } = await import('@/components/admin/profileTabs.js')
      try {
        registerProfileTab('user', { id: 'extra', label: 'extra.title', component: {},
          show: ({ config, applicationPermissions }) => applicationPermissions(config.permissions.extra, 'extra') })
        const vm = shell({ applicationPermissions: vi.fn((permissions, access) => permissions === 'granted' && access === 'extra') })
        vm.$root.config.permissions = { extra: 'granted' }
        expect(CibSeven.computed.userMenuItems.call(vm).map(i => i.key)).toContain('extra')
        vm.$root.config.permissions = { extra: 'denied' }
        expect(CibSeven.computed.userMenuItems.call(vm).map(i => i.key)).not.toContain('extra')
      } finally {
        resetProfileTabs()
      }
    })

    it('knows the signed-in user only while the account menu is offered', () => {
      const vm = shell()
      expect(vm.accountMenuUserId).toBe('ada')
      vm.$root.config.layout.showUserSettings = false
      expect(vm.accountMenuUserId).toBeNull()
      vm.$root.config.layout.showUserSettings = true
      vm.$root.user = null
      expect(vm.accountMenuUserId).toBeNull()
    })

    it('opens the dialog a header item asks for', () => {
      const show = vi.fn()
      CibSeven.methods.onHeaderSelect.call({ $refs: { about: { show } } }, { modal: 'about' })
      expect(show).toHaveBeenCalled()
      expect(() => CibSeven.methods.onHeaderSelect.call({ $refs: {} }, { key: 'other' })).not.toThrow()
    })
  })

  // The account menu offers the tabs of the account page, which depend on the engine's details of the user
  describe('account user', () => {
    const ADA = { id: 'ada', firstName: 'Ada', lastName: 'Lovelace', email: 'ada@example.org' }
    const shell = ({ canSearch = true, menuUserId = 'ada' } = {}) => ({
      accountUserId: null,
      accountUser: null,
      accountMenuUserId: menuUserId,
      canSearchUsers: vi.fn(() => canSearch)
    })
    const load = vm => CibSeven.methods.loadAccountUser.call(vm)

    beforeEach(() => {
      AdminService.findUsers.mockReset()
    })

    // Not on every page load: only for the menu that offers the tabs
    it('loads the details when the user menu or the mobile menu opens', () => {
      const vm = { loadAccountUser: vi.fn() }
      CibSeven.methods.onHeaderOpen.call(vm, 'help')
      expect(vm.loadAccountUser).not.toHaveBeenCalled()
      CibSeven.methods.onHeaderOpen.call(vm, 'user')
      CibSeven.methods.onHeaderOpen.call(vm, null)
      expect(vm.loadAccountUser).toHaveBeenCalledTimes(2)
    })

    it('takes the details the engine has of the signed-in user, once', async () => {
      AdminService.findUsers.mockResolvedValue([ADA])
      const vm = shell()
      await load(vm)
      await load(vm)
      expect(AdminService.findUsers).toHaveBeenCalledTimes(1)
      expect(AdminService.findUsers).toHaveBeenCalledWith({ id: 'ada' })
      expect(vm).toMatchObject({ accountUserId: 'ada', accountUser: ADA })
    })

    it('does not search where the backend would refuse, and treats the user as without details', async () => {
      const vm = shell({ canSearch: false })
      await load(vm)
      expect(AdminService.findUsers).not.toHaveBeenCalled()
      expect(vm.accountUser).toMatchObject({ id: 'ada', noInfo: true })
    })

    it('loads nothing while the account menu is not offered', async () => {
      await load(shell({ menuUserId: null }))
      expect(AdminService.findUsers).not.toHaveBeenCalled()
    })

    it('drops details that arrive after somebody else signed in', async () => {
      let resolveAda
      AdminService.findUsers.mockReturnValueOnce(new Promise(resolve => { resolveAda = resolve }))
      const vm = shell()
      const ada = load(vm)
      vm.accountUserId = 'bob'
      resolveAda([ADA])
      await ada
      expect(vm.accountUser).toBeNull()
    })

    // The error handler reports the failure; the next opening of the menu tries again
    it('keeps the user without details when the search fails, and tries again next time', async () => {
      AdminService.findUsers.mockRejectedValueOnce(new Error('Network Error')).mockResolvedValueOnce([ADA])
      const vm = shell()
      await expect(load(vm)).resolves.toBeUndefined()
      expect(vm).toMatchObject({ accountUserId: null, accountUser: null })
      await load(vm)
      expect(vm.accountUser).toEqual(ADA)
    })
  })

  describe('navbar catalog', () => {
    it('applies registered nav group extenders, like the start page does', async () => {
      const { registerNavGroupsExtender } = await import('@/navigation/navGroups.js')
      const unregister = registerNavGroupsExtender(groups => [...groups, { id: 'data', show: true, items: [] }])
      try {
        const groups = CibSeven.computed.menuItems.call({ permissionsTaskList: true })
        expect(groups.at(-1).id).toBe('data')
      } finally {
        unregister()
      }
    })
  })
})
