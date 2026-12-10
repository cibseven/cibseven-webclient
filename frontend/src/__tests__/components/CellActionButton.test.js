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
import { describe, it, expect, afterEach } from 'vitest'
import { mountWithDefaults } from '../support/mountWithDefaults.js'
import CellActionButton from '@/components/common-components/CellActionButton.vue'

// The "simple icon" look (CIB7-1619) lives in the scoped CSS, which jsdom does not apply;
// these tests pin the markup the CSS hangs on and the click behaviour.
describe('CellActionButton', () => {
  let wrapper

  afterEach(() => {
    wrapper?.unmount()
  })

  it('renders a link-style button with the icon and title', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Copy link', icon: 'mdi-link' } })
    const button = wrapper.find('button')
    expect(button.classes()).toEqual(expect.arrayContaining(['btn', 'btn-link', 'hovered-button']))
    expect(button.attributes('title')).toBe('Copy link')
    expect(button.find('.mdi.mdi-18px.mdi-link').exists()).toBe(true)
  })

  // A comment before the root would make the template a fragment in development
  it.each([
    ['a button', {}, 'BUTTON'],
    ['a router link', { to: '/seven/auth/processes' }, 'A'],
    ['a link', { href: 'https://example.org' }, 'A']
  ])('has a single root element as %s', (_, props, tagName) => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Open', icon: 'mdi-eye', ...props } })
    expect(wrapper.element.tagName).toBe(tagName)
  })

  it('renders slot content without an icon', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'More' }, slots: { default: 'Load more' } })
    expect(wrapper.find('.mdi').exists()).toBe(false)
    expect(wrapper.find('button').text()).toBe('Load more')
  })

  it('emits click and stops propagation', async () => {
    let parentClicks = 0
    wrapper = mountWithDefaults({
      components: { CellActionButton },
      template: '<div @click="parentClick"><CellActionButton title="Clear" icon="mdi-close" @click="onClick"/></div>',
      data: () => ({ clicks: 0 }),
      methods: {
        parentClick() { parentClicks++ },
        onClick() { this.clicks++ }
      }
    })
    await wrapper.find('button').trigger('click')
    expect(wrapper.vm.clicks).toBe(1)
    expect(parentClicks).toBe(0)
  })

  // A button without a type submits the form it sits in, as the delete button of AdvancedSearchModal does
  it('does not submit a form it sits in', async () => {
    let submits = 0
    wrapper = mountWithDefaults({
      components: { CellActionButton },
      template: '<form @submit.prevent="onSubmit"><CellActionButton title="Delete" icon="mdi-delete-outline"/></form>',
      methods: { onSubmit() { submits++ } }
    }, { attachTo: document.body })
    const button = wrapper.find('button')
    expect(button.attributes('type')).toBe('button')
    button.element.click()
    expect(submits).toBe(0)
  })

  it('keeps a type passed by the parent', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Search' }, attrs: { type: 'submit' } })
    expect(wrapper.find('button').attributes('type')).toBe('submit')
  })

  it('passes attributes such as disabled and extra classes to the button', () => {
    wrapper = mountWithDefaults(CellActionButton, {
      props: { title: 'Search', icon: 'mdi-magnify' },
      attrs: { disabled: true, class: 'p-0' }
    })
    const button = wrapper.find('button')
    expect(button.attributes('disabled')).toBeDefined()
    expect(button.classes()).toContain('p-0')
  })

  it('renders a router link with the same hover class when "to" is set', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Open', icon: 'mdi-open-in-new', to: '/seven/auth/processes' } })
    const link = wrapper.find('a')
    expect(link.classes()).toContain('hovered-link')
    expect(link.attributes('title')).toBe('Open')
    expect(wrapper.find('button').exists()).toBe(false)
  })

  it('renders a link with href, and rel for a new window', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Docs', icon: 'mdi-book', href: 'https://example.org', target: '_blank' } })
    const link = wrapper.find('a')
    expect(link.attributes()).toMatchObject({ href: 'https://example.org', target: '_blank', rel: 'noopener noreferrer', title: 'Docs' })
    expect(link.classes()).toContain('hovered-link')
  })

  it('has no rel for a link in the same window', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Docs', href: 'https://example.org' } })
    expect(wrapper.find('a').attributes('rel')).toBeUndefined()
    expect(wrapper.find('a').attributes('target')).toBeUndefined()
  })

  it.each([
    ['a route', { to: '/seven/auth/processes' }],
    ['a URL', { href: 'https://example.org' }]
  ])('renders a disabled button instead of a link to %s', (_, props) => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Open', disabled: true, ...props } })
    expect(wrapper.find('a').exists()).toBe(false)
    expect(wrapper.find('button').attributes('disabled')).toBeDefined()
  })

  it('renders a light button with text in the light variant, the icon spaced from the text', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Edit', icon: 'mdi-pencil', variant: 'light' }, slots: { default: 'Edit' } })
    const button = wrapper.find('button')
    expect(button.classes()).toEqual(expect.arrayContaining(['btn', 'btn-sm', 'btn-light', 'd-inline-flex', 'align-items-center']))
    expect(button.classes()).not.toContain('hovered-button')
    expect(button.find('.mdi-pencil').classes()).toContain('me-1')
  })

  it('renders a light router link in the light variant', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Open', to: '/seven/auth/processes', variant: 'light' } })
    expect(wrapper.find('a').classes()).toEqual(expect.arrayContaining(['btn', 'btn-sm', 'btn-light']))
  })

  it('does not space an icon without text', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Edit', icon: 'mdi-pencil' } })
    expect(wrapper.find('.mdi-pencil').classes()).not.toContain('me-1')
  })

  it('uses the class of another icon font as it is, and hides the icon from screen readers', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Migrate', icon: 'icon-migration' } })
    const icon = wrapper.find('.icon-migration')
    expect(icon.classes()).not.toContain('mdi')
    expect(icon.attributes('aria-hidden')).toBe('true')
  })

  it('names the button with aria-label', () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Edit the user', icon: 'mdi-pencil', ariaLabel: 'Edit' } })
    expect(wrapper.find('button').attributes('aria-label')).toBe('Edit')
  })

  it('does not emit click for a router link', async () => {
    wrapper = mountWithDefaults(CellActionButton, { props: { title: 'Open', to: '/seven/auth/processes' } })
    wrapper.vm.onClick(new Event('click'))
    expect(wrapper.emitted('click')).toBeUndefined()
  })
})
