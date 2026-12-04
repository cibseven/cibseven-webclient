<!--

    Copyright CIB software GmbH and/or licensed to CIB software GmbH
    under one or more contributor license agreements. See the NOTICE file
    distributed with this work for additional information regarding copyright
    ownership. CIB software licenses this file to you under the Apache License,
    Version 2.0; you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

         http://www.apache.org/licenses/LICENSE-2.0

     Unless required by applicable law or agreed to in writing, software
     distributed under the License is distributed on an "AS IS" BASIS,
     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
     See the License for the specific language governing permissions and
     limitations under the License.

-->
<template>
  <div v-if="visibleActions.length > 0" class="actions-group d-inline-flex align-items-center gap-1"
    role="group" :aria-label="label">
    <template v-for="entry in inlineActions" :key="actionKey(entry)">
      <!-- b-button's `to` loses the href of its router-link, so a route action uses router-link directly -->
      <router-link v-if="isRoute(entry)" :to="entry.action" :class="['actions-group-button btn btn-sm text-decoration-none', 'btn-' + inlineVariant(entry)]"
        :title="tooltip(entry)" :aria-label="showInlineText(entry) ? null : entry.title">
        <span v-if="entry.icon" :class="[iconClass(entry.icon), { 'me-1': showInlineText(entry) }]" aria-hidden="true"></span>
        <template v-if="showInlineText(entry)">{{ entry.title }}</template>
      </router-link>
      <b-button v-else :variant="inlineVariant(entry)" size="sm" class="actions-group-button text-decoration-none"
        :href="isUrl(entry) ? entry.action : null"
        :role="isUrl(entry) ? 'link' : null"
        :target="isUrl(entry) ? entry.target : null"
        :rel="linkRel(entry)"
        :title="tooltip(entry)"
        :aria-label="showInlineText(entry) ? null : entry.title"
        @click="runCallback(entry, $event)">
        <span v-if="entry.icon" :class="[iconClass(entry.icon), { 'me-1': showInlineText(entry) }]" aria-hidden="true"></span>
        <template v-if="showInlineText(entry)">{{ entry.title }}</template>
      </b-button>
    </template>
    <b-dropdown v-if="menuActions.length > 0" ref="dropdown" class="actions-group-menu" variant="link" toggle-class="btn-sm"
      no-caret right :label="toggleLabel" @shown="onShown" @hidden="onHidden" @keydown="onToggleKeydown">
      <template #button-content>
        <span :class="[iconClass(icon), { 'me-1': title }]" :title="toggleLabel" aria-hidden="true"></span>
        <template v-if="title">{{ title }}</template>
      </template>
      <template v-for="(entry, index) in menuActions" :key="actionKey(entry)">
        <li v-if="index > 0 && entry.group !== menuActions[index - 1].group" role="none">
          <b-dropdown-divider></b-dropdown-divider>
        </li>
        <b-dropdown-item-button v-if="isCallback(entry)" role="none" :title="tooltip(entry)"
          @click="onMenuCallback(entry, $event)">
          <span v-if="entry.icon" :class="[iconClass(entry.icon), 'me-2']" aria-hidden="true"></span>{{ entry.title }}
        </b-dropdown-item-button>
        <b-dropdown-item v-else role="none" :title="tooltip(entry)" :href="menuHref(entry)"
          @click="onMenuLink(entry, $event)">
          <span v-if="entry.icon" :class="[iconClass(entry.icon), 'me-2']" aria-hidden="true"></span>{{ entry.title }}
        </b-dropdown-item>
      </template>
    </b-dropdown>
  </div>
</template>

<script>
/**
 * A row of action buttons: the first `pinnedButtons` actions are shown inline and the rest go
 * into a popup menu behind a "three dots" toggle (CIB7-2120). A menu never holds a single
 * action: when only one would be left over, it is shown inline instead.
 *
 * Each action is an object:
 * - `title` (required): visible text, or the accessible name of an icon-only button
 * - `tooltip`: native tooltip, falls back to `title`
 * - `icon`: mdi icon class, e.g. 'mdi-download', or the class of another icon font
 * - `isVisible`: callback (or boolean); the action is visible when it is not set
 * - `action`: a callback `(action, event)`, a URL string or a vue-router location object
 * - `target`: link target for a URL action, e.g. '_blank'
 * - `group`: menu items of different neighbouring groups are separated by a divider
 * - `key`: unique key, falls back to `title`
 *
 * The menu is a b-dropdown with the WAI-ARIA menu button keyboard model added here, as
 * b-dropdown has none: arrow keys on the toggle open the menu, arrow keys, Home/End and
 * type-ahead move between the items, Escape and Tab close the menu.
 */
export default {
  name: 'ActionsGroup',
  emits: [],
  props: {
    actions: {
      type: Array,
      required: true,
      validator: actions => actions.every(action => typeof action?.title === 'string')
    },
    pinnedButtons: { type: Number, default: 0 },
    // Text of the menu toggle; without it the toggle shows only the icon
    title: { type: String, default: null },
    icon: { type: String, default: 'mdi-dots-vertical' },
    // Accessible name of the whole group, e.g. "Actions for invoice.bpmn"
    label: { type: String, default: null },
    // Show the title next to the icon of the inline buttons
    inlineText: { type: Boolean, default: false }
  },
  data() {
    return {
      focusOnShow: 'first',
      menuOpen: false
    }
  },
  beforeUnmount() {
    window.removeEventListener('keydown', this.onMenuKeydown, true)
  },
  computed: {
    visibleActions() {
      return this.actions.filter(action => {
        const visible = action.isVisible
        return typeof visible === 'function' ? visible(action) : visible !== false
      })
    },
    pinnedCount() {
      const pinned = Math.max(0, this.pinnedButtons)
      return this.visibleActions.length <= pinned + 1 ? this.visibleActions.length : pinned
    },
    inlineActions() {
      return this.visibleActions.slice(0, this.pinnedCount)
    },
    menuActions() {
      return this.visibleActions.slice(this.pinnedCount)
    },
    toggleLabel() {
      return this.title || this.$t('actionsGroup.moreActions')
    }
  },
  methods: {
    actionKey(action) {
      return action.key ?? action.title
    },
    isCallback(action) {
      return typeof action.action === 'function'
    },
    isUrl(action) {
      return typeof action.action === 'string'
    },
    isRoute(action) {
      return action.action !== null && typeof action.action === 'object'
    },
    tooltip(action) {
      return action.tooltip || action.title
    },
    // mdi icons get the mdi base and size classes; another icon font's class is used as it is,
    // as the mdi base class would replace its font
    iconClass(icon) {
      return icon.startsWith('mdi-') ? ['mdi mdi-18px', icon] : [icon]
    },
    // A button with text is a light button; an icon-only one stays a link button
    inlineVariant(action) {
      return this.showInlineText(action) ? 'light' : 'link'
    },
    showInlineText(action) {
      return this.inlineText || !action.icon
    },
    linkRel(action) {
      return this.isUrl(action) && action.target === '_blank' ? 'noopener noreferrer' : null
    },
    menuHref(action) {
      return this.isRoute(action) ? this.$router.resolve(action.action).href : action.action
    },
    runCallback(action, event) {
      if (this.isCallback(action)) action.action(action, event)
    },
    toggleButton() {
      return this.$refs.dropdown?.$refs.toggleButton
    },
    menuItems() {
      return Array.from(this.$refs.dropdown?.$el.querySelectorAll('[role="menuitem"]') ?? [])
    },
    closeMenu() {
      this.$refs.dropdown.hide()
      this.toggleButton()?.focus()
    },
    onMenuCallback(action, event) {
      // Close first, so focus is back on the toggle before the callback may move it (e.g. a modal)
      this.closeMenu()
      this.runCallback(action, event)
    },
    onMenuLink(action, event) {
      const plainClick = !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey
      if (plainClick && this.isRoute(action)) {
        event.preventDefault()
        this.$router.push(action.action)
      } else if (plainClick && action.target && action.target !== '_self') {
        // b-dropdown-item cannot pass target/rel to its link
        event.preventDefault()
        window.open(action.action, action.target, 'noopener,noreferrer')
      }
      this.closeMenu()
    },
    onShown() {
      this.menuOpen = true
      // Bootstrap handles keydown on any .dropdown-menu from a capture listener on document, and
      // fails for b-dropdown menus, whose toggle has no data-bs-toggle attribute. A capture
      // listener on window runs before it, so the menu keys are handled and stopped there.
      window.addEventListener('keydown', this.onMenuKeydown, true)
      this.focusMenu()
    },
    onHidden() {
      this.menuOpen = false
      window.removeEventListener('keydown', this.onMenuKeydown, true)
    },
    focusMenu() {
      this.$nextTick(() => {
        const items = this.menuItems()
        items[this.focusOnShow === 'last' ? items.length - 1 : 0]?.focus()
        this.focusOnShow = 'first'
      })
    },
    focusItem(items, index) {
      items[(index + items.length) % items.length].focus()
    },
    // Arrow keys on the toggle open the menu; Enter and Space open it natively
    onToggleKeydown(event) {
      if (event.target !== this.toggleButton() || !['ArrowDown', 'ArrowUp'].includes(event.key)) return
      this.stop(event)
      this.focusOnShow = event.key === 'ArrowUp' ? 'last' : 'first'
      if (this.menuOpen) this.focusMenu()
      else this.$refs.dropdown.show()
    },
    onMenuKeydown(event) {
      const items = this.menuItems()
      const current = items.indexOf(event.target)
      if (current === -1) return
      switch (event.key) {
        case 'ArrowDown': this.stop(event); this.focusItem(items, current + 1); break
        case 'ArrowUp': this.stop(event); this.focusItem(items, current - 1); break
        case 'Home': this.stop(event); this.focusItem(items, 0); break
        case 'End': this.stop(event); this.focusItem(items, -1); break
        case 'Escape': this.stop(event); this.closeMenu(); break
        case 'Tab': this.$refs.dropdown.hide(); break
        default: this.typeAhead(event, items, current)
      }
    },
    typeAhead(event, items, current) {
      if (event.key.length !== 1 || event.ctrlKey || event.metaKey || event.altKey) return
      const char = event.key.toLowerCase()
      const ordered = [...items.slice(current + 1), ...items.slice(0, current + 1)]
      const match = ordered.find(item => item.textContent.trim().toLowerCase().startsWith(char))
      if (match) {
        this.stop(event)
        match.focus()
      }
    },
    stop(event) {
      event.preventDefault()
      event.stopPropagation()
    }
  }
}
</script>

<style lang="css" scoped>
/* The icon-only buttons, the menu toggle among them, show a background on hover */
.actions-group .btn-link:hover,
.actions-group :deep(.actions-group-menu > .btn-link:hover) {
  background-color: var(--bs-secondary-bg);
}
</style>
