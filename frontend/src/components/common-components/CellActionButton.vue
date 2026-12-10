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
  <router-link v-bind="$attrs" v-if="to && !disabled" :to="to" :title="title" :aria-label="ariaLabel"
    :class="['text-decoration-none', variantClasses.link]">
    <span v-if="icon" :class="iconClasses" aria-hidden="true"></span>
    <slot></slot>
  </router-link>
  <a v-bind="$attrs" v-else-if="href && !disabled" :href="href" :target="target" :rel="rel" :title="title" :aria-label="ariaLabel"
    :class="['text-decoration-none', variantClasses.link]">
    <span v-if="icon" :class="iconClasses" aria-hidden="true"></span>
    <slot></slot>
  </a>
  <button v-else type="button" v-bind="$attrs" @click.stop="onClick" :class="variantClasses.button" :title="title" :aria-label="ariaLabel"
    :disabled="disabled">
    <span v-if="icon" :class="iconClasses" aria-hidden="true"></span>
    <slot></slot>
  </button>
</template>

<script>
/**
 * The button of a table cell or an action group: a "simple icon" (`variant` 'link', the default),
 * or a light button with text (`variant` 'light'). It is a router link with `to`, a link with
 * `href`, and otherwise a button that emits `click`; the click does not reach the row. A disabled
 * one is a disabled button whatever its kind, as a link cannot be disabled.
 *
 * The template has no comment before its root: Vue keeps comments in development, which would
 * make it a fragment, without a single root element for `$el` and the attributes.
 */
export default {
  name: 'CellActionButton',
  inheritAttrs: false,
  emits: ['click'],
  props: {
    title: { type: String, required: true },
    // An mdi icon (`mdi-…`) gets the mdi base and size classes; another icon font's class is used as it is
    icon: { type: String, required: false, default: undefined },
    to: { type: [String, Object], default: undefined },
    // A URL, opened in `target`; `_blank` gets `rel="noopener noreferrer"`
    href: { type: String, default: undefined },
    target: { type: String, default: undefined },
    // Names a button without text for screen readers, where the title alone is not read
    ariaLabel: { type: String, default: undefined },
    disabled: { type: Boolean, default: false },
    variant: { type: String, default: 'link', validator: variant => ['link', 'light'].includes(variant) }
  },
  computed: {
    iconClasses() {
      const classes = this.icon.startsWith('mdi-') ? ['mdi mdi-18px', this.icon] : [this.icon]
      return this.$slots.default ? [...classes, 'me-1'] : classes
    },
    rel() {
      return this.target === '_blank' ? 'noopener noreferrer' : undefined
    },
    // A light button centres its icon and its text: the 18px icon is taller than the text, which would
    // otherwise sit on the baseline below the middle
    variantClasses() {
      return this.variant === 'light'
        ? { link: 'btn btn-sm btn-light d-inline-flex align-items-center', button: 'btn btn-sm btn-light d-inline-flex align-items-center' }
        : { link: 'rounded hovered-link', button: 'btn btn-link hovered-button' }
    }
  },
  methods: {
    onClick(event) {
      if (!this.to && !this.href) {
        this.$emit('click', event)
      }
    }
  }
}
</script>

<style lang="css" scoped>
/* "Simple icon" for both link and button: $secondary, $dark on hover plus a grey background, $dark plus
   an outline on keyboard focus only. The background belongs to hover alone, so there is no box after a
   mouse click; the outline is drawn inside the button so it is not clipped by the table cell */

.hovered-link,
.hovered-button {
  display: block;
  margin: 0px;
  padding: 4px 8px;
  border-radius: var(--bs-border-radius);
  background-color: transparent;
  color: var(--bs-secondary);
  transition: color 0.15s ease, background-color 0.15s ease;
}
.hovered-link:hover,
.hovered-button:not(:disabled):hover {
  background-color: var(--bs-gray-500);
}
.hovered-link:hover,
.hovered-button:not(:disabled):hover,
.hovered-link:focus-visible,
.hovered-button:focus-visible {
  color: var(--bs-dark) !important;
}
.hovered-link:focus:not(:focus-visible),
.hovered-button:focus:not(:focus-visible) {
  outline: 0 !important;
}
.hovered-link:focus-visible,
.hovered-button:focus-visible {
  outline: 2px solid var(--bs-dark) !important;
  outline-offset: -2px !important;
}

</style>
