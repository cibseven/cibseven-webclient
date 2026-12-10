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
    role="group" :aria-label="toggleTooltip || toggleLabel">

    <template v-for="entry in inlineActions" :key="actionKey(entry)">
      <CellActionButton :variant="showInlineText(entry) ? 'light' : 'link'"
        :to="isRoute(entry) ? entry.action : undefined"
        :href="isUrl(entry) ? entry.action : undefined"
        :target="isUrl(entry) ? entry.target : undefined"
        :icon="entry.icon"
        :disabled="!isEnabled(entry)"
        :title="actionTooltipButton(entry)"
        :aria-label="showInlineText(entry) ? undefined : actionLabel(entry)"
        @click="onInlineClick(entry, $event)">
        <!-- only a button with text gets the slot: CellActionButton spaces its icon from it -->
        <template v-if="showInlineText(entry)" #default>{{ actionLabel(entry) }}</template>
      </CellActionButton>
    </template>

    <!-- A Bootstrap dropdown, as b-dropdown of @cib/common-frontend renders it, with the toggle and
         the clicks handled here: the toggle carries the tooltip, and a click is not stopped, so the
         menus of other groups see it and close -->
    <div v-if="menuActions.length > 0" ref="dropdown" class="dropdown actions-group-menu">

      <button v-if="toggleSizeSmall" :id="toggleId" ref="toggleButton" type="button" :class="['btn btn-sm', 'btn-link', 'hovered-button']"
        :aria-haspopup="true" :aria-expanded="String(menuOpen)" :aria-label="toggleLabel" :title="toggleTooltip"
        @click="toggleMenu" @keydown="onToggleKeydown">
        <span class="mdi mdi-18px mdi-dots-vertical" aria-hidden="true"></span>
      </button>

      <button v-else :id="toggleId" ref="toggleButton" type="button" :class="['btn btn-sm', 'btn-light', 'd-inline-flex align-items-center']"
        :aria-haspopup="true" :aria-expanded="String(menuOpen)" :aria-label="toggleLabel" :title="toggleTooltip"
        @click="toggleMenu" @keydown="onToggleKeydown">
        <span class="ms-1">{{ toggleLabel }}</span>
        <span :class="['mdi mdi-18px ms-1', menuOpen ? 'mdi-chevron-up' : 'mdi-chevron-down']" aria-hidden="true"></span>
      </button>

      <!-- named by its toggle, as in the WAI-ARIA menu button pattern -->
      <ul class="dropdown-menu dropdown-menu-end" role="menu" :aria-labelledby="toggleId">
        <li v-for="section in menuSections" :key="actionKey(section[0])" class="actions-group-section" role="none">
          <ul class="list-unstyled m-0" role="group">
            <template v-for="entry in section" :key="actionKey(entry)">
              <!-- b-dropdown-item(-button) has no disabled state: a disabled item stays focusable
                   for the arrow keys, as WAI-ARIA asks, and does nothing -->
              <li v-if="!isEnabled(entry)" role="none">
                <button type="button" role="menuitem" class="dropdown-item disabled" aria-disabled="true" :title="actionTooltipMenu(entry)">
                  <span v-if="entry.icon" :class="[iconClass(entry.icon), 'me-2']" aria-hidden="true"></span>{{ actionLabel(entry) }}
                </button>
              </li>
              <b-dropdown-item-button v-else-if="isCallback(entry)" role="none" :title="actionTooltipMenu(entry)"
                @click="onMenuCallback(entry, $event)">
                <span v-if="entry.icon" :class="[iconClass(entry.icon), 'me-2']" aria-hidden="true"></span>{{ actionLabel(entry) }}
              </b-dropdown-item-button>
              <b-dropdown-item v-else role="none" :title="actionTooltipMenu(entry)" :href="menuHref(entry)"
                @click="onMenuLink(entry, $event)">
                <span v-if="entry.icon" :class="[iconClass(entry.icon), 'me-2']" aria-hidden="true"></span>{{ actionLabel(entry) }}
              </b-dropdown-item>
            </template>
          </ul>
        </li>
      </ul>

    </div>
  </div>
</template>

<script>
import { useId } from 'vue'
import { Dropdown } from 'bootstrap'
import CellActionButton from '@/components/common-components/CellActionButton.vue'

/**
 * A row of action buttons: the first `pinnedButtons` actions are shown inline and the rest go
 * into a popup menu behind an "Actions" toggle, or a three-dots one (`toggleSize` 'sm') (CIB7-2120). A menu never holds a single
 * action: when only one would be left over, it is shown inline instead.
 *
 * Each action is an object:
 * - `title` (required): visible text, or the accessible name of an icon-only button
 * - `tooltip`: native tooltip, falls back to `title`
 * - `icon`: mdi icon class, e.g. 'mdi-download', or the class of another icon font
 * - `isVisible`: callback (or boolean); the action is visible when it is not set
 * - `isEnabled`: callback (or boolean); the action is enabled when it is not set. A disabled
 *   action is still shown, greyed out, so the group keeps its size
 * - `action`: a callback `(action, event)`, a URL string or a vue-router location object
 * - `target`: link target for a URL action, e.g. '_blank'
 * - `group`: neighbouring menu items of one group form a section; a line separates the sections
 * - `key`: unique key, falls back to `title`
 *
 * The menu is a Bootstrap dropdown with the WAI-ARIA menu button keyboard model added here, as
 * Bootstrap's own works only for toggles with `data-bs-toggle`: arrow keys on the toggle open the
 * menu, arrow keys, Home/End and type-ahead move between the items, Escape and Tab close the menu.
 * A click outside the group closes it too.
 */
export default {
  name: 'ActionsGroup',
  components: { CellActionButton },
  emits: [],
  props: {
    actions: {
      type: Array,
      required: true,
      validator: actions => actions.every(action => typeof action?.title === 'string')
    },
    pinnedButtons: { type: Number, default: 0 },
    // Tooltip for the whole group, like "Process definition actions": the name of the group and
    // the tooltip of the menu toggle
    tooltip: { type: String, default: null },
    // Show the title next to the icon of the inline buttons
    inlineText: { type: Boolean, default: false },
    // The menu toggle: 'lg' shows "Actions" and a chevron, 'sm' only a three-dots icon
    toggleSize: { type: String, default: 'lg', validator: size => ['sm', 'lg'].includes(size) }
  },
  setup() {
    // The id of the menu toggle, which names the menu: one per group, as a table has a group per row
    return { toggleId: useId() }
  },
  data() {
    return {
      focusOnShow: 'first',
      menuOpen: false
    }
  },
  beforeUnmount() {
    this.removeMenuListeners()
    if (this.$refs.toggleButton) Dropdown.getInstance(this.$refs.toggleButton)?.dispose()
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
    // The menu items split where the group changes, as in the sections of the navigation menu
    menuSections() {
      return this.menuActions.reduce((sections, action, index) => {
        if (index === 0 || action.group !== this.menuActions[index - 1].group) sections.push([])
        sections.at(-1).push(action)
        return sections
      }, [])
    },
    toggleLabel() {
      return this.$t('actionsGroup.actions')
    },
    toggleTooltip() {
      return this.tooltip
    },
    toggleSizeSmall() {
      return this.toggleSize === 'sm'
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
    isEnabled(action) {
      const enabled = action.isEnabled
      return typeof enabled === 'function' ? enabled(action) : enabled !== false
    },
    actionLabel(action) {
      return action.title
    },
    actionTooltipButton(action) {
      if (this.showInlineText(action)) return action.tooltip
      return action.tooltip || action.title
    },
    actionTooltipMenu(action) {
      // no need to repeat the title for menu items
      return action.tooltip
    },
    // mdi icons get the mdi base and size classes; another icon font's class is used as it is,
    // as the mdi base class would replace its font
    iconClass(icon) {
      return icon.startsWith('mdi-') ? ['mdi mdi-18px', icon] : [icon]
    },
    showInlineText(action) {
      return this.inlineText || !action.icon
    },
    menuHref(action) {
      return this.isRoute(action) ? this.$router.resolve(action.action).href : action.action
    },
    // CellActionButton keeps its click from the document, where the menu would see it and close:
    // an inline action closes the menu itself
    onInlineClick(action, event) {
      this.hideMenu()
      this.runCallback(action, event)
    },
    runCallback(action, event) {
      if (this.isCallback(action) && this.isEnabled(action)) action.action(action, event)
    },
    toggleButton() {
      return this.$refs.toggleButton
    },
    menuItems() {
      return Array.from(this.$refs.dropdown?.querySelectorAll('[role="menuitem"]') ?? [])
    },
    // The menu is shown and hidden through Bootstrap, which positions it; the toggle may come and
    // go with the menu actions, so its Dropdown is created when the menu opens
    showMenu() {
      if (this.menuOpen || !this.$refs.toggleButton) return
      Dropdown.getOrCreateInstance(this.$refs.toggleButton).show()
      this.menuOpen = true
      // Bootstrap handles keydown on any .dropdown-menu from a capture listener on document, and
      // fails for toggles without a data-bs-toggle attribute. A capture listener on window runs
      // before it, so the menu keys are handled and stopped there.
      window.addEventListener('keydown', this.onMenuKeydown, true)
      document.addEventListener('click', this.onDocumentClick)
      this.focusMenu()
    },
    hideMenu() {
      if (!this.menuOpen) return
      Dropdown.getInstance(this.$refs.toggleButton)?.hide()
      this.menuOpen = false
      this.removeMenuListeners()
    },
    toggleMenu() {
      if (this.menuOpen) this.hideMenu()
      else this.showMenu()
    },
    removeMenuListeners() {
      window.removeEventListener('keydown', this.onMenuKeydown, true)
      document.removeEventListener('click', this.onDocumentClick)
    },
    // A click outside the group closes the menu; one on the toggle or in the menu is handled there
    onDocumentClick(event) {
      if (!this.$refs.dropdown?.contains(event.target)) this.hideMenu()
    },
    closeMenu() {
      this.hideMenu()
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
      else this.showMenu()
    },
    onMenuKeydown(event) {
      // Escape closes the open menu wherever the focus is
      if (event.key === 'Escape') {
        this.stop(event)
        this.closeMenu()
        return
      }
      const items = this.menuItems()
      const current = items.indexOf(event.target)
      if (current === -1) return
      switch (event.key) {
        case 'ArrowDown': this.stop(event); this.focusItem(items, current + 1); break
        case 'ArrowUp': this.stop(event); this.focusItem(items, current - 1); break
        case 'Home': this.stop(event); this.focusItem(items, 0); break
        case 'End': this.stop(event); this.focusItem(items, -1); break
        case 'Tab': this.hideMenu(); break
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
/* The menu looks like the one of the navigation (NavCluster): a thin border, and sections that
   space the items, so the menu does not */
.actions-group :deep(.actions-group-menu .dropdown-menu) {
  --bs-dropdown-padding-y: 0;
  --bs-dropdown-border-color: var(--bs-gray-600);
  --bs-dropdown-border-radius: .3rem;
  --bs-dropdown-box-shadow: 0 8px 8px 0 rgba(89, 121, 155, .2);
  /* keeps the hover background of the items inside the rounded corners */
  overflow: hidden;
}
/* The keyboard focus ring of the menu items, as in the menus of the header (CIBHeaderFlow): the
   theme's dark 2px ring, inside the item, so the clipping of the menu does not cut off its sides.
   It is an inset shadow, as b-dropdown-item-button sets `outline-offset: 0 !important` inline. An
   inset shadow starts inside the border, so the theme's 4px left border of .dropdown-item (the
   marker of the active item) gives way to as much padding: the ring reaches the edge of the menu,
   and the text stays where it is */
.actions-group :deep(.actions-group-menu .dropdown-item:focus-visible) {
  outline: none !important;
  border-left-width: 0 !important;
  padding-left: calc(0.7rem + 4px) !important;
  box-shadow: inset 0 0 0 2px var(--bs-dark) !important;
}
.actions-group-section {
  padding: 4px 0;
  border-bottom: 1px solid var(--bs-gray-400);
}
.actions-group-section:last-child {
  border-bottom: 0;
}

.hovered-button {
  display: block;
  margin: 0px;
  padding: 4px 8px;
  border-radius: var(--bs-border-radius);
  background-color: transparent;
  color: var(--bs-secondary);
  transition: color 0.15s ease, background-color 0.15s ease;
}
/* The toggle of an open menu keeps the hover look */
.hovered-button:not(:disabled):hover,
.hovered-button[aria-expanded="true"] {
  background-color: var(--bs-gray-500);
}
.hovered-button:not(:disabled):hover,
.hovered-button[aria-expanded="true"],
.hovered-button:focus-visible {
  color: var(--bs-dark) !important;
}
.hovered-button:focus:not(:focus-visible) {
  outline: 0 !important;
}
.hovered-button:focus-visible {
  outline: 2px solid var(--bs-dark) !important;
  outline-offset: -2px !important;
}

</style>
