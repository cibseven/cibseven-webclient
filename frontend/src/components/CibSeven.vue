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
  <div class="h-100 d-flex flex-column">
    <CIBHeaderFlow v-if="$root.header === 'true'" ref="headerFlow" class="flex-shrink-0" :languages="$root.config.supportedLanguages.sort()" :user="$root.user"
      :nav-clusters="navClusters" :utility-clusters="utilityClusters" :user-items="userMenuItems" :user-to="userMenuTo"
      @logout="logout" @select="onHeaderSelect" @open="onHeaderOpen">
      <div class="me-auto d-flex flex-row overflow-hidden" style="min-height: 38px;">
        <!-- Always the theme's logo.svg, the one file a theme replaces, so a customer's logo is never replaced by CIB seven's
             (it is the mark alone, shown as an icon). On the home page, the
             user's own account page and the pages before sign-in it comes with a text (logoText);
             elsewhere it stands alone beside the page title. A name too long for the header ends in an ellipsis (the
             link's tooltip has it in full); the icon never shrinks. Styled by the cib-brand classes below. -->
        <b-navbar-brand ref="brandHome" class="cib-brand py-0 d-flex align-items-center" :class="{ 'cib-brand-with-name': showLogoText }"
          :aria-label="brandLabel" :title="brandLabel" to="/seven/auth/start">
          <img class="cib-brand-icon" alt="" :src="$root.logoPath"/>
          <span v-if="showLogoText" class="cib-brand-name text-truncate" aria-hidden="true">{{ logoText }}</span>
        </b-navbar-brand>
        <div v-if="pageTitle" style="max-height: 38px; min-width: 0;" class="d-flex align-items-center overflow-hidden flex-shrink-1">
          <span class="border-start border-secondary py-3 me-3"></span>
          <h1 style="line-height: normal"
          class="cib-page-title h4 m-0 text-secondary text-truncate">{{ pageTitle }}</h1>
        </div>
        <h1 v-else-if="isStartPage" class="visually-hidden">{{ $t('navigation.home') + ' - ' + $t('navigation.menu') }}</h1>
      </div>

      <template v-if="$root.user && startableProcesses && $route.name === 'tasklist'" #actions>
        <button type="button" class="cib-nav-action" :title="$t('start.startProcess.title')"
          :aria-label="$t('start.startProcess.title')" aria-haspopup="dialog" @click="openStartProcess()">
          <span class="mdi mdi-18px mdi-rocket" aria-hidden="true"></span>
          <span class="d-none d-md-inline">{{ $t('start.startProcess.title') }}</span>
        </button>
      </template>
    </CIBHeaderFlow>

    <!-- Messages for every logged-in user, e.g. system notifications of the enterprise edition -->
    <div v-if="$root.user" class="flex-shrink-0">
      <PluginSlot name="app-banner" :params="{ user: $root.user }"></PluginSlot>
    </div>

    <main class="flex-grow-1 overflow-hidden d-flex flex-column">
      <router-view class="flex-grow-1 overflow-hidden" ref="down"></router-view>
    </main>

    <b-modal ref="ieNotification" :title="$t('seven.titleInfo')">
      <div class="container-fluid">
        <div class="row">
          {{ $t('ienotify.text') }}
        </div>
      </div>
      <template v-slot:modal-footer>
        <div class="row w-100 me-0">
          <div class="col col-8 p-0 pt-1"><b-form-checkbox v-model="rememberNotShow">{{$t('ienotify.remember')}}</b-form-checkbox></div>
          <div class="col col-4"><b-button variant="primary" @click="doNotShowIeNotification();$refs.ieNotification.hide()" class="float-right">{{ $t('start.close') }}</b-button></div>
        </div>
      </template>
    </b-modal>

    <ShortcutsModal ref="shortcuts"></ShortcutsModal>
    <SupportModal ref="support" v-if="$root.config.layout.showSupportInfo"></SupportModal>
    <AboutModal ref="about"></AboutModal>
    <FeedbackModal ref="report" url="feedback" :email="$root.user && $root.user.email" @report="$refs.down.$emit('report', $event)"></FeedbackModal>

    <GlobalEvents 
      v-for="shortcut in globalShortcuts" 
      :key="shortcut.id" 
      @keydown="handleShortcut($event, shortcut)">
    </GlobalEvents>

  </div>
</template>

<script>
import platform from 'platform'
import { permissionsMixin } from '@/permissions.js'
import navigationPermissionsMixin from '@/mixins/navigationPermissionsMixin.js'
import { getGlobalNavigationShortcuts, checkKeyMatch } from '@/utils/shortcuts.js'
import ShortcutsModal from '@/components/modals/ShortcutsModal.vue'
import AboutModal from '@/components/modals/AboutModal.vue'
import SupportModal from '@/components/modals/SupportModal.vue'
import CIBHeaderFlow from '@/components/common-components/CIBHeaderFlow.vue'
import FeedbackModal from '@/components/modals/FeedbackModal.vue'
import PluginSlot from '@/components/common/PluginSlot.vue'
import { updateAppTitle } from '@/utils/init'
import { buildNavGroups, extendNavGroups, projectGroupsForNavbar, permissionFlagsFromVm, itemsToSections, singleDestination } from '@/navigation/navGroups.js'
import { profileTabRouteName, findProfileUser } from '@/components/admin/utils.js'
import { profileTabs } from '@/components/admin/profileTabs.js'

// The names of the route and of the routes it is nested in, so a tab of a page (a child route) counts as the page.
// That includes the layout routes every page sits in ('seven', 'auth', 'admin'), so no menu item may name one of
// those in routeName or activeRouteNames, or it would be marked on every page below it.
function routeNames(route) {
  return [route.name, ...(route.matched ?? []).map(record => record.name)].filter(Boolean)
}

export default {
  name: 'CibSeven',
  components: { ShortcutsModal, AboutModal, SupportModal, CIBHeaderFlow, FeedbackModal, PluginSlot },
  mixins: [permissionsMixin, navigationPermissionsMixin],
  inject: ['isMobile'],
  emits: [],
  data: function() {
    return {
       rememberNotShow: false,
       // The details of the user accountUserId, which decide the account menu's tabs: loaded when the menu first opens
       accountUserId: null,
       accountUser: null
    }
  },
  watch: {
    // when the title of the view inside top navbar is changed
    // => let's change title of the whole web-page in browser
    pageTitle: function(title) {
      this.refreshAppTitle(title)
    }
  },
  computed: {
    productName() {
      return this.$root.config.productNamePageTitle || this.$t('login.productName')
    },
    // Label and tooltip of the logo, which leads to the start page
    brandLabel() {
      return `${this.productName} - ${this.$t('navigation.home')}`
    },
    // Same catalog and extensions as the start page and hub pages (see buildVisibleNavGroups)
    menuItems: function() {
      return extendNavGroups(buildNavGroups(permissionFlagsFromVm(this)), this)
    },
    computedMenuItems: function() {
      return this.getVisibleMenuItems(this.menuItems)
    },
    isStartPage: function() {
      return this.$route.name === 'start'
    },
    // The text beside the logo, the translation key navigation.logoText. A theme whose logo already shows the name
    // sets it to an empty string. A language without the key shows no text: there is no fallback language, so $t
    // would return the key itself.
    logoText: function() {
      return this.$te('navigation.logoText') ? this.$t('navigation.logoText') : ''
    },
    // The account page and the pages before sign-in have no page title next to the icon, so they
    // show the logo text beside it like the start page
    showLogoText: function() {
      if (!this.logoText) return false
      return this.isStartPage || routeNames(this.$route).some(name => ['account', 'login', 'loggedOut', 'setup'].includes(name))
    },
    // The catalog as header clusters: the icon leads to the section, the menu title to its overview page
    navClusters: function() {
      return this.computedMenuItems.map(tool => {
        const single = singleDestination(tool)?.to
        return {
          id: tool.id,
          label: this.$t(tool.title),
          icon: tool.icon,
          iconImage: tool.iconImage,
          to: single ?? this.getToolDefaultTo(tool),
          // The menu title always opens the overview page, even when it has a single tile
          titleTo: tool.startTo ?? single ?? null,
          active: this.isToolActive(tool),
          sections: itemsToSections(tool.items).map(section => section.map(item => ({
            key: item.href ?? JSON.stringify(item.to) ?? item.title,
            label: this.$t(item.title),
            tooltip: this.$t(item.tooltip || item.title),
            to: item.to,
            href: item.href,
            external: item.external,
            active: this.isMenuItemActive(item)
          })))
        }
      })
    },
    utilityClusters: function() {
      const clusters = []
      if (this.$root.config.layout.showFeedbackButton) {
        clusters.push({ id: 'feedback', label: this.$t('seven.feedback'), icon: 'mdi-message-alert-outline', modal: 'report' })
      }
      if (this.$root.config.layout.showInfoAndHelp && this.helpMenuItems.length > 0) {
        clusters.push({
          id: 'help',
          label: this.$t('navigation.infoAndHelp'),
          icon: 'mdi-help-circle-outline',
          sections: [this.helpMenuItems.map(item => ({
            key: item.href ?? item.ref,
            label: this.$t(item.title),
            tooltip: this.$t(item.tooltip),
            href: item.href,
            external: item.type === 'link',
            modal: item.ref
          }))]
        })
      }
      return clusters
    },
    // The signed-in user while the account menu is offered to them
    accountMenuUserId: function() {
      if (!this.$root.user || !this.$root.config.layout.showUserSettings || !this.permissionsUserProfile) return null
      return this.$root.user.id
    },
    // The account page, which opens the first tab it shows, so the avatar needs no details to link to it
    userMenuTo: function() {
      return this.accountMenuUserId ? { name: 'account', params: { userId: this.accountMenuUserId } } : null
    },
    userMenuItems: function() {
      if (!this.accountMenuUserId) return []
      // The tabs the account page shows (see profileTabs.js)
      // Until the signed-in user's details are loaded, a user without details: just the preferences
      const user = (this.accountUserId === this.accountMenuUserId && this.accountUser) || { id: this.accountMenuUserId, noInfo: true }
      const context = {
        user, editMode: false, ownAccount: true, config: this.$root.config,
        applicationPermissions: this.applicationPermissions
      }
      return profileTabs('user').filter(tab => tab.show(context)).map(tab => {
        const label = tab.menuLabel ?? tab.label
        return {
          key: tab.id,
          label: this.$t(label),
          tooltip: this.$t(tab.menuTooltip ?? label),
          to: { name: profileTabRouteName('account', tab.id), params: { userId: this.accountMenuUserId } },
          active: this.$route.name === profileTabRouteName('account', tab.id)
        }
      })
    },
    helpMenuItems: function() {
      const items = []
      if (this.$root.config.flowLinkHelp) items.push({ type: 'link', href: this.$root.config.flowLinkHelp, title: 'infoAndHelp.flowLinkHelp', tooltip: 'infoAndHelp.flowLinkHelp' })
      if (this.$root.config.flowLinkAccessibility) items.push({ type: 'link', href: this.$root.config.flowLinkAccessibility, title: 'infoAndHelp.flowLinkAccessibility', tooltip: 'infoAndHelp.flowLinkAccessibility' })
      if (this.$root.config.flowLinkTerms) items.push({ type: 'link', href: this.$root.config.flowLinkTerms, title: 'infoAndHelp.flowLinkTerms', tooltip: 'infoAndHelp.flowLinkTerms' })
      if (this.$root.config.flowLinkPrivacy) items.push({ type: 'link', href: this.$root.config.flowLinkPrivacy, title: 'infoAndHelp.flowLinkPrivacy', tooltip: 'infoAndHelp.flowLinkPrivacy' })
      if (this.$root.config.flowLinkImprint) items.push({ type: 'link', href: this.$root.config.flowLinkImprint, title: 'infoAndHelp.flowLinkImprint', tooltip: 'infoAndHelp.flowLinkImprint' })
      if (this.$root.user) items.push({ type: 'button', ref: 'shortcuts', title: 'infoAndHelp.shortcuts.title', tooltip: 'infoAndHelp.shortcuts.tooltip' })
      if (this.$root.config.layout.showSupportInfo) items.push({ type: 'button', ref: 'support', title: 'infoAndHelp.flowModalSupport.modalText', tooltip: 'infoAndHelp.flowModalSupport.modalText' })
      items.push({ type: 'button', ref: 'about', title: 'infoAndHelp.about.title', tooltip: 'infoAndHelp.about.tooltip' })
      return items
    },
    // when route is changed => let's change title of the view inside top navbar
    pageTitle: function() {
      if (this.$route.meta?.title) {
        return this.$t(this.$route.meta.title)
      }
      let title = ''
      this.computedMenuItems.some(tool => {
        if (!tool.items) {
           return false
        }
        const item = tool.items.find(i => !i.divider && this.isMenuItemActive(i))
        if (item) {
          // exceptional case with 'Processes' menu item
          if (this.$route.name === 'process') {
            const hasInstanceIdParam = this.$route.params?.instanceId?.length > 0
            if (hasInstanceIdParam) {
              title = this.$t('start.cockpit.process-instance.title')
            }
            else {
              title = this.$t('start.cockpit.process-definition.title')
            }
          }
          else if (this.$route.name === 'decision-list') {
            title = this.$t('start.cockpit.decisions.title')
          }
          // default
          if (!title) {
            title = this.$t(item.title)
          }
          return true
        }
        else {
          if (this.$route.name === 'decision-version') {
            title = this.$t('start.cockpit.decision-definition.title')
          }
          else if (this.$route.name === 'decision-instance') {
            title = this.$t('start.cockpit.decision-instance.title')
          }
        }
        return false
      })
      return title
    },
    globalShortcuts() {
      const shortcuts = getGlobalNavigationShortcuts(this.$root.config)
      return shortcuts.filter(shortcut => {
        // Apply permission checks based on the route
        if (shortcut.route.includes('/seven/auth/start-process') || shortcut.route.includes('/seven/auth/tasks')) {
          return this.permissionsTaskList
        }
        if (shortcut.route.includes('/seven/auth/processes')) {
          return this.permissionsCockpit
        }
        return true
      })
    }
  },
  mounted: function () {
    if (platform.name === 'IE') {
      const isNotifiedUser = localStorage.getItem('ienotify')
      if (!isNotifiedUser) this.$refs.ieNotification.show() //must notify the user
    }
    this.refreshAppTitle(this.pageTitle)
    // Focus the brand-home link for screen reader accessibility when user is logged in
    if (this.$root.user) {
      this.$nextTick(() => this.focusBrandLink())
    }
  },
  methods: {
    // A header menu opened: its cluster's id, or null for the mobile menu, which holds them all
    onHeaderOpen: function(clusterId) {
      if (clusterId === 'user' || clusterId === null) this.loadAccountUser()
    },
    // Once per signed-in user
    loadAccountUser: async function() {
      const userId = this.accountMenuUserId
      if (!userId || this.accountUserId === userId) return
      this.accountUserId = userId
      this.accountUser = null
      try {
        const user = await findProfileUser(userId, this.canSearchUsers())
        // Not if signed in as somebody else meanwhile
        if (this.accountUserId === userId) this.accountUser = user
      } catch {
        // The error handler has reported it; the menu tries again when it next opens
        if (this.accountUserId === userId) this.accountUserId = null
      }
    },
    // Browsers ring a focus set on load as if it came from the keyboard. The ring stays
    // hidden until the first key press, so keyboard users still see where they are. The header
    // hides it (CIBHeaderFlow): EE renders this template from its own component, where this
    // component's scoped styles do not apply.
    focusBrandLink: function() {
      const brandLink = this.$refs.headerFlow && this.$refs.brandHome?.$refs.brandLink
      if (!brandLink) return
      brandLink.classList.add('initial-focus')
      brandLink.focus()
      document.addEventListener('keydown', () => brandLink.classList.remove('initial-focus'), { once: true, capture: true })
    },
    // override this method to add/remove menu items
    getVisibleMenuItems: function(items) {
      return projectGroupsForNavbar(items)
    },
    getToolDefaultTo: function(tool) {
      return tool.defaultTo || tool.items.find(item => item.to)?.to || '/seven/auth/start'
    },
    onHeaderSelect: function(item) {
      if (item.modal) this.$refs[item.modal]?.show()
    },
    isToolActive: function(tool) {
      if (tool.startTo?.name && this.$route.name === tool.startTo.name) return true
      if (tool.hubRouteNames?.includes(this.$route.name)) return true
      return tool.items.some(item => this.isMenuItemActive(item))
    },
    isMenuItemActive: function(item) {
      if (item.routeName || item.activeRouteNames) {
        return routeNames(this.$route).some(name => name === item.routeName || !!item.activeRouteNames?.includes(name))
      }
      if (!item.active) {
        return false
      }
      // Entries match whole path segments: 'seven/auth/tasks' does not match '/seven/auth/tasks-home'.
      // A leading '/' is optional; a trailing '/' matches anything below that path.
      const path = this.$route.path
      return item.active.some(entry => {
        const a = entry.replace(/^\//, '')
        if (item.activeExact) return path.endsWith(`/${a}`)
        if (a.endsWith('/')) return path.includes(`/${a}`)
        return path.endsWith(`/${a}`) || path.includes(`/${a}/`)
      })
    },
    logout: function() {
      // The logged-out page signs the user out, while it shows what is going on
      this.$router.push({ name: 'loggedOut' })
    },
    openStartProcess: function() {
      this.$eventBus.emit('openStartProcess')
    },
    handleShortcut: function(event, shortcut) {
      // Check if the current key combination matches the shortcut
      const isMatch = checkKeyMatch(event, shortcut.keys)
      if (isMatch) {
        event.preventDefault()
        this.$router.push(shortcut.route)
      }
    },
    doNotShowIeNotification: function() { if (this.rememberNotShow) localStorage.setItem('ienotify', true) },
    // change title of the whole web-page in browser
    refreshAppTitle: function (title) {
      switch (this.$route.name) {
        case 'adminUser':
        case 'adminUsers':
        case 'createUser':
        case 'adminGroup':
        case 'adminGroups':
        case 'createGroup':
        case 'authorizations':
        case 'authorizationType':
        case 'createTenant':
        case 'adminTenant':
        case 'adminTenants':
          // "CIB seven | Admin | <view>"
          updateAppTitle(
            this.productName,
            this.$t('start.admin.title'),
            title
          )
          break
        default:
          // "CIB seven | <view>"
          updateAppTitle(
            this.productName,
            title
          )
          break
      }
    }
  }
}
</script>

<!-- Not scoped: EE renders this template from its own component (CibSevenEE extends CibSeven), where scoped styles
     do not apply. The cib-brand prefix keeps the global classes to the brand. -->
<style>
/* The brand keeps its size beside the page title; with the product name it may shrink, and the name gives way */
.cib-brand {
  flex-shrink: 0;
}
.cib-brand.cib-brand-with-name {
  flex-shrink: 1;
  min-width: 0;
}
/* The icon file pads the mark, so 23.75px draws it at the intended size (matched by eye; whole pixels look visibly
   too small or too big). No left margin: the navbar's own 1rem padding is the space to the edge. */
.cib-brand-icon {
  flex-shrink: 0;
  height: 23.75px;
  margin: 7px 0 7.25px 0;
}
/* 0.75rem (12px) from the icon. The name and the page title sit 1px higher than the flex centre puts them, where
   their letters line up with the icon by eye; shifted by position, so the header's height and layout stay the same */
.cib-brand-name {
  position: relative;
  top: -1px;
  margin-left: 0.75rem;
  min-width: 0;
  font-family: 'Segoe UI', -apple-system, BlinkMacSystemFont, Roboto, 'Helvetica Neue', sans-serif;
  font-size: 22px;
  font-weight: 400;
  line-height: normal;
  color: var(--bs-dark);
}
.cib-page-title {
  position: relative;
  top: -1px;
}
</style>
