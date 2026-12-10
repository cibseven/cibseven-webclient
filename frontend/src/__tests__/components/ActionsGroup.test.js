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
import { describe, it, expect, vi, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import { createRouter, createWebHashHistory } from 'vue-router'
import { BDropdownItem, BDropdownItemButton } from '@cib/common-frontend'
import ActionsGroup from '@/components/common-components/ActionsGroup.vue'

// Mounted with the real dropdown items from @cib/common-frontend, because the
// markup under test is partly theirs (roles); the dropdown itself is ActionsGroup's own.

function createTestRouter() {
  const component = { template: '<div></div>' }
  return createRouter({
    history: createWebHashHistory(),
    routes: [
      { path: '/', component },
      { path: '/deployments/:id', name: 'deployment', component }
    ]
  })
}

let wrapper
afterEach(() => {
  wrapper?.unmount()
  wrapper = null
})

function createWrapper(props = {}, router = createTestRouter()) {
  wrapper = mount(ActionsGroup, {
    props,
    attachTo: document.body,
    global: {
      plugins: [router],
      mocks: { $t: (key) => key },
      stubs: {
        'b-dropdown-item': BDropdownItem,
        'b-dropdown-item-button': BDropdownItemButton
      }
    }
  })
  return wrapper
}

const actionsOf = (count, extra = {}) => Array.from({ length: count }, (_, i) => ({
  title: `Action ${i + 1}`, icon: `mdi-icon-${i + 1}`, action: vi.fn(), ...extra
}))

// The inline actions are CellActionButtons; their wrappers read and click the rendered button or link
const inlineButtons = (w) => w.findAllComponents({ name: 'CellActionButton' })
const menuItems = (w) => w.findAll('[role="menuitem"]')
const toggle = (w) => w.find('.actions-group-menu > button')
const isOpen = (w) => w.find('.dropdown-menu').classes('show')

describe('ActionsGroup.vue', () => {
  describe('splitting into inline buttons and menu', () => {
    // The use cases from CIB7-2120. A menu never holds a single action.
    it.each([
      [1, 0, 1, 0],
      [2, 0, 0, 2],
      [1, 1, 1, 0],
      [2, 1, 2, 0],
      [3, 1, 1, 2],
      [4, 2, 2, 2],
      [3, 5, 3, 0]
    ])('%i actions with pinnedButtons=%i give %i inline buttons and %i menu items', (total, pinned, inline, menu) => {
      createWrapper({ actions: actionsOf(total), pinnedButtons: pinned })
      expect(inlineButtons(wrapper)).toHaveLength(inline)
      expect(menuItems(wrapper)).toHaveLength(menu)
      expect(toggle(wrapper).exists()).toBe(menu > 0)
    })

    it('keeps the order: pinned actions first, the rest in the menu', () => {
      createWrapper({ actions: actionsOf(3), pinnedButtons: 1 })
      expect(inlineButtons(wrapper)[0].attributes('aria-label')).toBe('Action 1')
      expect(menuItems(wrapper).map(item => item.text())).toEqual(['Action 2', 'Action 3'])
    })

    it('renders nothing when no action is visible', () => {
      createWrapper({ actions: actionsOf(2, { isVisible: () => false }) })
      expect(wrapper.find('.actions-group').exists()).toBe(false)
    })

    it('counts only visible actions; an action without isVisible is visible', () => {
      const isVisible = vi.fn(() => false)
      const actions = [...actionsOf(2), { title: 'Hidden', action: vi.fn(), isVisible }, { title: 'Off', action: vi.fn(), isVisible: false }]
      createWrapper({ actions, pinnedButtons: 1 })
      // 2 visible with 1 pinned: both inline, no menu
      expect(inlineButtons(wrapper)).toHaveLength(2)
      expect(toggle(wrapper).exists()).toBe(false)
      expect(isVisible).toHaveBeenCalledWith(actions[2])
    })

    it('treats a negative pinnedButtons as 0', () => {
      createWrapper({ actions: actionsOf(2), pinnedButtons: -1 })
      expect(inlineButtons(wrapper)).toHaveLength(0)
      expect(menuItems(wrapper)).toHaveLength(2)
    })
  })

  describe('inline buttons', () => {
    it('are icon-only by default, named by the title, with the tooltip as title', () => {
      createWrapper({ actions: [{ title: 'Download', tooltip: 'Download the file', icon: 'mdi-download', action: vi.fn() }] })
      const button = inlineButtons(wrapper)[0]
      expect(button.element.tagName).toBe('BUTTON')
      expect(button.attributes('aria-label')).toBe('Download')
      expect(button.attributes('title')).toBe('Download the file')
      expect(button.text()).toBe('')
      expect(button.classes()).toContain('btn-link')
      const icon = button.find('.mdi')
      expect(icon.classes()).toContain('mdi-download')
      expect(icon.attributes('aria-hidden')).toBe('true')
    })

    it('show the title next to the icon with inlineText', () => {
      createWrapper({ actions: [{ title: 'Download', icon: 'mdi-download', action: vi.fn() }], inlineText: true })
      const button = inlineButtons(wrapper)[0]
      expect(button.text()).toBe('Download')
      // with text, the button gets a border
      expect(button.classes()).toContain('btn-light')
      expect(button.classes()).not.toContain('btn-link')
      expect(button.attributes('aria-label')).toBeUndefined()
      // the text already shows the title, so there is no tooltip without one of its own
      expect(button.attributes('title')).toBeUndefined()
      expect(button.find('.mdi').classes()).toContain('me-1')
    })

    it('show the own tooltip of a button with text, and the title of an icon-only button without one', () => {
      createWrapper({ actions: [
        { title: 'Download', tooltip: 'Download the file', icon: 'mdi-download', action: vi.fn() },
        { title: 'Open', icon: 'mdi-eye', action: vi.fn() }
      ], inlineText: true, pinnedButtons: 2 })
      expect(inlineButtons(wrapper)[0].attributes('title')).toBe('Download the file')

      createWrapper({ actions: [{ title: 'Open', icon: 'mdi-eye', action: vi.fn() }] })
      expect(inlineButtons(wrapper)[0].attributes('title')).toBe('Open')
    })

    // The mdi base class would replace the font of another icon font (e.g. EE's 'icon-migration')
    it('use the class of a non-mdi icon as it is, inline and in the menu', () => {
      createWrapper({ actions: [{ title: 'Migrate', icon: 'icon-migration', action: vi.fn() }, ...actionsOf(2)], pinnedButtons: 1 })
      expect(inlineButtons(wrapper)[0].find('[aria-hidden="true"]').classes()).toEqual(['icon-migration'])
      wrapper.unmount()
      createWrapper({ actions: [...actionsOf(1), { title: 'Migrate', icon: 'icon-migration', action: vi.fn() }] })
      expect(menuItems(wrapper)[1].find('[aria-hidden="true"]').classes()).toEqual(['icon-migration', 'me-2'])
    })

    it('show the title when the action has no icon', () => {
      createWrapper({ actions: [{ title: 'Download', action: vi.fn() }] })
      const button = inlineButtons(wrapper)[0]
      expect(button.text()).toBe('Download')
      expect(button.find('.mdi').exists()).toBe(false)
    })

    it('call a callback action with the action and the event', async () => {
      const actions = actionsOf(1)
      createWrapper({ actions })
      await inlineButtons(wrapper)[0].trigger('click')
      expect(actions[0].action).toHaveBeenCalledWith(actions[0], expect.any(Event))
    })

    it('render a URL action as a link, with rel for a new window', () => {
      createWrapper({ actions: [
        { title: 'Docs', action: 'https://example.org/docs', target: '_blank' },
        { title: 'Same window', action: 'https://example.org/' }
      ], pinnedButtons: 1 })
      const [blank, same] = inlineButtons(wrapper)
      expect(blank.element.tagName).toBe('A')
      expect(blank.attributes()).toMatchObject({ href: 'https://example.org/docs', target: '_blank', rel: 'noopener noreferrer' })
      expect(same.attributes('target')).toBeUndefined()
      expect(same.attributes('rel')).toBeUndefined()
    })

    it('render a route action as a router link', async () => {
      const router = createTestRouter()
      createWrapper({ actions: [{ title: 'Open', action: { name: 'deployment', params: { id: 'd1' } } }] }, router)
      const link = inlineButtons(wrapper)[0]
      expect(link.element.tagName).toBe('A')
      expect(link.attributes('href')).toBe('#/deployments/d1')
      expect(link.attributes('role')).toBeUndefined()
      expect(link.classes()).toEqual(expect.arrayContaining(['btn', 'btn-sm', 'btn-light']))
    })

    it('render an icon-only route action as a simple icon link', () => {
      createWrapper({ actions: [{ title: 'Open', icon: 'mdi-eye', action: { name: 'deployment', params: { id: 'd1' } } }] })
      expect(inlineButtons(wrapper)[0].classes()).toContain('hovered-link')
    })

    // The inline buttons are CellActionButtons, which keep their click from the row and the document
    it('uses CellActionButton for the inline actions, with the light variant for a button with text', () => {
      createWrapper({ actions: [{ title: 'Edit', icon: 'mdi-pencil', action: () => {} }, { title: 'Open', icon: 'mdi-eye', action: () => {} }], inlineText: true, pinnedButtons: 2 })
      const buttons = wrapper.findAllComponents({ name: 'CellActionButton' })
      expect(buttons.map(button => button.props('variant'))).toEqual(['light', 'light'])
      expect(buttons[0].props()).toMatchObject({ icon: 'mdi-pencil', disabled: false })
      expect(buttons[0].props('title')).toBeUndefined()
      expect(buttons[0].text()).toBe('Edit')
    })

    it('closes an open menu on a click on an inline action', async () => {
      const action = vi.fn()
      createWrapper({ actions: [{ title: 'Edit', icon: 'mdi-pencil', action }, { title: 'A' }, { title: 'B' }], pinnedButtons: 1 })
      await toggle(wrapper).trigger('click')
      expect(isOpen(wrapper)).toBe(true)
      await inlineButtons(wrapper)[0].trigger('click')
      expect(isOpen(wrapper)).toBe(false)
      expect(action).toHaveBeenCalledOnce()
    })
  })

  describe('menu', () => {
    // The default toggle shows its text, so it looks like a button, as the inline buttons with text do
    it('shows "Actions" and a chevron, without an icon, on the default toggle, as a light button', () => {
      createWrapper({ actions: actionsOf(2) })
      const button = toggle(wrapper)
      expect(button.attributes('aria-label')).toBe('actionsGroup.actions')
      expect(button.attributes('aria-haspopup')).toBe('true')
      expect(button.classes()).not.toContain('dropdown-toggle')
      expect(button.text()).toBe('actionsGroup.actions')
      expect(button.classes()).toContain('btn-light')
      expect(button.classes()).not.toContain('btn-link')
      // the text and the taller chevron are centred, not on one baseline
      expect(button.classes()).toEqual(expect.arrayContaining(['d-inline-flex', 'align-items-center']))
      const icons = button.findAll('.mdi')
      expect(icons).toHaveLength(1)
      expect(icons[0].classes()).toContain('mdi-chevron-down')
      expect(button.find('.mdi-dots-vertical').exists()).toBe(false)
      expect(button.find('[title]').exists()).toBe(false)
    })

    // The small toggle is icon-only: the label stays its accessible name
    it('shows only the three-dots icon on the small toggle', () => {
      createWrapper({ actions: actionsOf(2), toggleSize: 'sm' })
      const button = toggle(wrapper)
      expect(button.attributes('aria-label')).toBe('actionsGroup.actions')
      expect(button.text()).toBe('')
      const icons = button.findAll('.mdi')
      expect(icons).toHaveLength(1)
      expect(icons[0].classes()).toContain('mdi-dots-vertical')
      expect(icons[0].classes()).not.toContain('me-1')
      expect(icons[0].attributes('aria-hidden')).toBe('true')
      expect(button.find('[title]').exists()).toBe(false)
    })

    // ActionsGroup is a library export: a group inside a form must not submit it
    it.each(['lg', 'sm'])('gives the %s toggle the type "button", so it does not submit a form', (toggleSize) => {
      createWrapper({ actions: actionsOf(2), toggleSize })
      expect(toggle(wrapper).attributes('type')).toBe('button')
    })

    // WAI-ARIA menu button pattern: the menu is named by its toggle
    it.each(['lg', 'sm'])('names the menu by the %s toggle', (toggleSize) => {
      createWrapper({ actions: actionsOf(2), toggleSize })
      const id = toggle(wrapper).attributes('id')
      expect(id).toBeTruthy()
      expect(wrapper.find('[role="menu"]').attributes('aria-labelledby')).toBe(id)
      expect(document.getElementById(id)).toBe(toggle(wrapper).element)
    })

    // A table has a group in each row
    it('names the menu of each group by its own toggle', () => {
      wrapper = mount({
        components: { ActionsGroup },
        data: () => ({ actions: actionsOf(2) }),
        template: '<div><ActionsGroup :actions="actions" /><ActionsGroup :actions="actions" toggle-size="sm" /></div>'
      }, {
        attachTo: document.body,
        global: { plugins: [createTestRouter()], mocks: { $t: (key) => key } }
      })
      const ids = wrapper.findAll('.actions-group-menu > button').map(button => button.attributes('id'))
      expect(new Set(ids).size).toBe(2)
      expect(wrapper.findAll('[role="menu"]').map(menu => menu.attributes('aria-labelledby'))).toEqual(ids)
    })

    it('names the group "Actions" when it has no tooltip', () => {
      createWrapper({ actions: actionsOf(2) })
      expect(wrapper.find('[role="group"]').attributes('aria-label')).toBe('actionsGroup.actions')
    })

    it.each(['lg', 'sm'])('shows the tooltip on the %s toggle and uses it as the name of the group', (toggleSize) => {
      createWrapper({ actions: actionsOf(2), tooltip: 'Actions of invoice.bpmn', toggleSize })
      expect(wrapper.find('[role="group"]').attributes('aria-label')).toBe('Actions of invoice.bpmn')
      expect(toggle(wrapper).attributes('title')).toBe('Actions of invoice.bpmn')
      expect(toggle(wrapper).text()).toBe(toggleSize === 'lg' ? 'actionsGroup.actions' : '')
      expect(toggle(wrapper).findAll('.mdi')).toHaveLength(1)
    })

    it('opens and closes the menu with the toggle, and tells it in aria-expanded', async () => {
      createWrapper({ actions: actionsOf(2) })
      expect(toggle(wrapper).attributes('aria-expanded')).toBe('false')
      await toggle(wrapper).trigger('click')
      expect(isOpen(wrapper)).toBe(true)
      expect(toggle(wrapper).attributes('aria-expanded')).toBe('true')
      expect(toggle(wrapper).find('.mdi-chevron-up').exists()).toBe(true)
      await toggle(wrapper).trigger('click')
      expect(isOpen(wrapper)).toBe(false)
      expect(toggle(wrapper).attributes('aria-expanded')).toBe('false')
    })

    it('closes the menu on a click outside the group, and keeps it open on a click in the menu', async () => {
      createWrapper({ actions: actionsOf(2) })
      await toggle(wrapper).trigger('click')
      wrapper.find('.dropdown-menu').element.click()
      await nextTick()
      expect(isOpen(wrapper)).toBe(true)
      document.body.click()
      await nextTick()
      expect(isOpen(wrapper)).toBe(false)
    })

    // The toggle click is not stopped, so the open menu of another group closes
    it('closes the open menu of another group when the menu of this one opens', async () => {
      createWrapper({ actions: actionsOf(2) })
      const first = wrapper
      const second = mount(ActionsGroup, { props: { actions: actionsOf(2) }, attachTo: document.body, global: { plugins: [createTestRouter()], mocks: { $t: key => key } } })
      await toggle(first).trigger('click')
      await toggle(second).trigger('click')
      expect(isOpen(first)).toBe(false)
      expect(isOpen(second)).toBe(true)
      second.unmount()
    })

    it('closes the menu on Escape wherever the focus is, and stops listening once closed', async () => {
      createWrapper({ actions: actionsOf(2) })
      await toggle(wrapper).trigger('click')
      document.body.focus()
      window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
      await nextTick()
      expect(isOpen(wrapper)).toBe(false)
      expect(document.activeElement).toBe(toggle(wrapper).element)

      const removeWindow = vi.spyOn(window, 'removeEventListener')
      const removeDocument = vi.spyOn(document, 'removeEventListener')
      await toggle(wrapper).trigger('click')
      await toggle(wrapper).trigger('click')
      expect(removeWindow).toHaveBeenCalledWith('keydown', expect.any(Function), true)
      expect(removeDocument).toHaveBeenCalledWith('click', expect.any(Function))
      removeWindow.mockRestore()
      removeDocument.mockRestore()
    })

    // The sm toggle is an icon, as the icon-only inline buttons; the lg one has text, as the light ones
    it.each([['lg', 'btn-light'], ['sm', 'btn-link']])('gives the %s toggle the %s variant', (toggleSize, variantClass) => {
      createWrapper({ actions: actionsOf(2), toggleSize })
      expect(toggle(wrapper).classes()).toContain(variantClass)
    })

    it('shows a chevron after the text that points down when closed and up when open', async () => {
      createWrapper({ actions: actionsOf(2) })
      const chevron = () => toggle(wrapper).findAll('.mdi').at(-1)
      expect(chevron().classes()).toEqual(expect.arrayContaining(['mdi-chevron-down', 'ms-1']))
      expect(chevron().classes()).not.toContain('mdi-chevron-up')
      expect(chevron().attributes('aria-hidden')).toBe('true')

      await toggle(wrapper).trigger('click')
      await nextTick()
      expect(isOpen(wrapper)).toBe(true)
      expect(chevron().classes()).toContain('mdi-chevron-up')
      expect(chevron().classes()).not.toContain('mdi-chevron-down')

      await toggle(wrapper).trigger('click')
      await nextTick()
      expect(isOpen(wrapper)).toBe(false)
      expect(chevron().classes()).toContain('mdi-chevron-down')
    })

    it('puts every item in an li with role none, inside the role menu list', () => {
      createWrapper({ actions: [...actionsOf(1), { title: 'Link', action: 'https://example.org/' }] })
      const menu = wrapper.find('.dropdown-menu')
      expect(menu.attributes('role')).toBe('menu')
      const items = menu.find('[role="group"]').findAll(':scope > li')
      expect(items.map(li => li.attributes('role'))).toEqual(['none', 'none'])
      expect(menuItems(wrapper)[0].attributes('title')).toBeUndefined()
      // a menu item shows its title, so it has no tooltip without one of its own
      expect(items.map(li => li.attributes('title'))).toEqual([undefined, undefined])
    })

    it('shows the own tooltip of a menu item as its title', () => {
      createWrapper({ actions: [...actionsOf(1), { title: 'Link', tooltip: 'Open example.org', action: 'https://example.org/' }] })
      const items = wrapper.find('.dropdown-menu [role="group"]').findAll(':scope > li')
      expect(items.map(li => li.attributes('title'))).toEqual([undefined, 'Open example.org'])
    })

    // A section starts where the group changes, so a group that comes back gets a new one
    it('puts neighbouring items of one group into a section', () => {
      const actions = [
        { title: 'A', action: vi.fn(), group: 'view' },
        { title: 'B', action: vi.fn(), group: 'view' },
        { title: 'C', action: vi.fn(), group: 'edit' },
        { title: 'D', action: vi.fn(), group: 'view' }
      ]
      createWrapper({ actions })
      const sections = wrapper.find('.dropdown-menu').findAll(':scope > li')
      expect(sections.map(li => li.findAll('[role="menuitem"]').map(item => item.text())))
        .toEqual([['A', 'B'], ['C'], ['D']])
      // An li with role none holds a list with role group, which is valid inside a role menu
      expect(sections.map(li => li.classes('actions-group-section'))).toEqual([true, true, true])
      expect(sections.map(li => li.attributes('role'))).toEqual(['none', 'none', 'none'])
      expect(sections.map(li => li.find(':scope > ul').attributes('role'))).toEqual(['group', 'group', 'group'])
      expect(wrapper.find('hr').exists()).toBe(false)
    })

    it('has one section when no action has a group', () => {
      createWrapper({ actions: actionsOf(3) })
      expect(wrapper.findAll('.actions-group-section')).toHaveLength(1)
    })

    it('runs a callback item, closes the menu and returns focus to the toggle', async () => {
      const actions = actionsOf(2)
      createWrapper({ actions })
      await toggle(wrapper).trigger('click')
      expect(isOpen(wrapper)).toBe(true)
      await menuItems(wrapper)[1].trigger('click')
      expect(actions[1].action).toHaveBeenCalledWith(actions[1], expect.any(Event))
      expect(isOpen(wrapper)).toBe(false)
      expect(document.activeElement).toBe(toggle(wrapper).element)
    })

    it('links a route item to the resolved href and navigates with the router', async () => {
      const router = createTestRouter()
      const push = vi.spyOn(router, 'push')
      const route = { name: 'deployment', params: { id: 'd1' } }
      createWrapper({ actions: [...actionsOf(1), { title: 'Open', action: route }] }, router)
      const link = menuItems(wrapper)[1]
      expect(link.attributes('href')).toBe('#/deployments/d1')
      await link.trigger('click')
      expect(push).toHaveBeenCalledWith(route)
    })

    it('leaves a modified click on a route item to the browser', async () => {
      const router = createTestRouter()
      const push = vi.spyOn(router, 'push')
      createWrapper({ actions: [...actionsOf(1), { title: 'Open', action: { name: 'deployment', params: { id: 'd1' } } }] }, router)
      await menuItems(wrapper)[1].trigger('click', { ctrlKey: true })
      expect(push).not.toHaveBeenCalled()
    })

    it('opens a URL item with a target through window.open, without opener', async () => {
      const open = vi.spyOn(window, 'open').mockImplementation(() => null)
      createWrapper({ actions: [...actionsOf(1), { title: 'Docs', action: 'https://example.org/docs', target: '_blank' }] })
      const link = menuItems(wrapper)[1]
      expect(link.attributes('href')).toBe('https://example.org/docs')
      await link.trigger('click')
      expect(open).toHaveBeenCalledWith('https://example.org/docs', '_blank', 'noopener,noreferrer')
      open.mockRestore()
    })

    it('leaves a URL item without a target to the browser', async () => {
      const open = vi.spyOn(window, 'open').mockImplementation(() => null)
      createWrapper({ actions: [...actionsOf(1), { title: 'Docs', action: 'https://example.org/docs' }] })
      const event = new MouseEvent('click', { bubbles: true, cancelable: true })
      // jsdom does not navigate; stop it from logging "not implemented"
      menuItems(wrapper)[1].element.addEventListener('click', e => { expect(e.defaultPrevented).toBe(false); e.preventDefault() })
      menuItems(wrapper)[1].element.dispatchEvent(event)
      expect(open).not.toHaveBeenCalled()
      open.mockRestore()
    })
  })

  describe('disabled actions', () => {
    // A disabled action stays in the group, so the group keeps its size while it is disabled
    it('shows a disabled inline callback button that does not run its callback', async () => {
      const actions = actionsOf(1, { isEnabled: () => false })
      createWrapper({ actions })
      const button = inlineButtons(wrapper)[0]
      expect(button.element.tagName).toBe('BUTTON')
      expect(button.attributes('disabled')).toBeDefined()
      await button.trigger('click')
      expect(actions[0].action).not.toHaveBeenCalled()
    })

    it('accepts a boolean, and treats a missing isEnabled as enabled', () => {
      createWrapper({ actions: [...actionsOf(1, { isEnabled: false }), ...actionsOf(1)].map((a, i) => ({ ...a, title: `A${i}` })), pinnedButtons: 2 })
      const [disabled, enabled] = inlineButtons(wrapper)
      expect(disabled.attributes('disabled')).toBeDefined()
      expect(enabled.attributes('disabled')).toBeUndefined()
    })

    it('enables the button again when isEnabled turns true', async () => {
      createWrapper({ actions: actionsOf(1, { isEnabled: false }) })
      expect(inlineButtons(wrapper)[0].attributes('disabled')).toBeDefined()
      await wrapper.setProps({ actions: actionsOf(1, { isEnabled: true }) })
      expect(inlineButtons(wrapper)[0].attributes('disabled')).toBeUndefined()
    })

    // A link cannot be disabled, so a disabled URL or route action is a disabled button without href
    it.each([
      ['URL', 'https://example.org/docs'],
      ['route', { name: 'deployment', params: { id: 'd1' } }]
    ])('shows a disabled %s action as a disabled button without href', (_, action) => {
      createWrapper({ actions: [{ title: 'Open', icon: 'mdi-open-in-new', action, target: '_blank', isEnabled: false }] })
      const button = inlineButtons(wrapper)[0]
      expect(button.element.tagName).toBe('BUTTON')
      expect(button.attributes('disabled')).toBeDefined()
      expect(button.attributes('href')).toBeUndefined()
      expect(button.attributes('target')).toBeUndefined()
      expect(button.attributes('rel')).toBeUndefined()
    })

    it('shows a disabled menu item that stays focusable and does nothing when clicked', async () => {
      const actions = actionsOf(3)
      actions[1].isEnabled = false
      actions[1].tooltip = 'Not available'
      createWrapper({ actions })
      await toggle(wrapper).trigger('click')
      await nextTick()
      const item = menuItems(wrapper)[1]
      expect(item.element.tagName).toBe('BUTTON')
      expect(item.classes()).toEqual(expect.arrayContaining(['dropdown-item', 'disabled']))
      expect(item.attributes('aria-disabled')).toBe('true')
      expect(item.attributes('disabled')).toBeUndefined()
      expect(item.attributes('title')).toBe('Not available')
      expect(item.text()).toBe('Action 2')
      await item.trigger('click')
      expect(actions[1].action).not.toHaveBeenCalled()
      expect(isOpen(wrapper)).toBe(true)
      expect(menuItems(wrapper)).toHaveLength(3)
    })
  })

  describe('keyboard', () => {
    const items = () => menuItems(wrapper).map(item => item.element)
    const press = async (target, key, options = {}) => {
      await target.trigger('keydown', { key, ...options })
      await nextTick()
    }
    const focused = () => document.activeElement

    async function openWithKey(key = 'ArrowDown') {
      createWrapper({ actions: [
        { title: 'Edit', action: vi.fn() },
        { title: 'Download', action: vi.fn() },
        { title: 'Delete', action: vi.fn() }
      ] })
      await press(toggle(wrapper), key)
    }

    it('opens the menu with ArrowDown on the toggle and focuses the first item', async () => {
      await openWithKey('ArrowDown')
      expect(isOpen(wrapper)).toBe(true)
      expect(focused()).toBe(items()[0])
    })

    it('opens the menu with ArrowUp on the toggle and focuses the last item', async () => {
      await openWithKey('ArrowUp')
      expect(isOpen(wrapper)).toBe(true)
      expect(focused()).toBe(items()[2])
    })

    it('moves focus into an already open menu on an arrow key', async () => {
      await openWithKey()
      toggle(wrapper).element.focus()
      await press(toggle(wrapper), 'ArrowUp')
      expect(focused()).toBe(items()[2])
    })

    it('focuses the first item when the menu is opened with a click', async () => {
      createWrapper({ actions: actionsOf(2) })
      await toggle(wrapper).trigger('click')
      await nextTick()
      expect(focused()).toBe(items()[0])
    })

    it('ignores other keys on the toggle', async () => {
      createWrapper({ actions: actionsOf(2) })
      await press(toggle(wrapper), 'x')
      expect(isOpen(wrapper)).toBe(false)
    })

    it('moves with the arrow keys and wraps around', async () => {
      await openWithKey()
      const menu = () => wrapper.find(':focus')
      await press(menu(), 'ArrowDown')
      expect(focused()).toBe(items()[1])
      await press(menu(), 'ArrowDown')
      await press(menu(), 'ArrowDown')
      expect(focused()).toBe(items()[0])
      await press(menu(), 'ArrowUp')
      expect(focused()).toBe(items()[2])
    })

    it('jumps to the ends with Home and End', async () => {
      await openWithKey()
      await press(wrapper.find(':focus'), 'End')
      expect(focused()).toBe(items()[2])
      await press(wrapper.find(':focus'), 'Home')
      expect(focused()).toBe(items()[0])
    })

    it('moves to the next item starting with a typed character', async () => {
      await openWithKey()
      await press(wrapper.find(':focus'), 'd')
      expect(focused()).toBe(items()[1])
      await press(wrapper.find(':focus'), 'D')
      expect(focused()).toBe(items()[2])
      await press(wrapper.find(':focus'), 'd')
      expect(focused()).toBe(items()[1])
    })

    it('ignores a typed character no item starts with, and modified keys', async () => {
      await openWithKey()
      await press(wrapper.find(':focus'), 'z')
      await press(wrapper.find(':focus'), 'd', { ctrlKey: true })
      expect(focused()).toBe(items()[0])
    })

    it('closes with Escape and returns focus to the toggle', async () => {
      await openWithKey()
      await press(wrapper.find(':focus'), 'Escape')
      expect(isOpen(wrapper)).toBe(false)
      expect(focused()).toBe(toggle(wrapper).element)
    })

    it('closes on Tab and leaves the focus move to the browser', async () => {
      await openWithKey()
      const event = new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true })
      focused().dispatchEvent(event)
      expect(event.defaultPrevented).toBe(false)
      expect(isOpen(wrapper)).toBe(false)
    })

    // Bootstrap's keydown handler for .dropdown-menu is a capture listener on document and throws
    // for toggles without data-bs-toggle, as the one of ActionsGroup, so the handled keys must not
    // even reach the document's capture phase
    it('keeps the handled keys away from the document', async () => {
      const onDocument = vi.fn()
      document.addEventListener('keydown', onDocument, true)
      try {
        await openWithKey()
        onDocument.mockClear() // the ArrowDown on the toggle is not inside the menu
        for (const key of ['ArrowDown', 'ArrowUp', 'Home', 'End', 'd', 'Escape']) {
          await press(wrapper.find(':focus'), key)
        }
        expect(onDocument).not.toHaveBeenCalled()
      } finally {
        document.removeEventListener('keydown', onDocument, true)
      }
    })

    it('leaves keys outside the menu alone while it is open', async () => {
      await openWithKey()
      const outside = document.createElement('input')
      document.body.appendChild(outside)
      const event = new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true, cancelable: true })
      outside.dispatchEvent(event)
      expect(event.defaultPrevented).toBe(false)
      outside.remove()
    })

    it('stops listening on window once the menu is closed or unmounted', async () => {
      const remove = vi.spyOn(window, 'removeEventListener')
      await openWithKey()
      const listener = remove.mock.calls.length
      await press(wrapper.find(':focus'), 'Escape')
      expect(remove.mock.calls.slice(listener)).toContainEqual(['keydown', expect.any(Function), true])
      remove.mockClear()
      wrapper.unmount()
      wrapper = null
      expect(remove).toHaveBeenCalledWith('keydown', expect.any(Function), true)
      remove.mockRestore()
    })
  })
})
