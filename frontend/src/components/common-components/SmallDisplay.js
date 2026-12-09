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

import { isMobile } from '@/utils/init.js'

// Bootstrap's `md` breakpoint: below it, the display counts as small
export const SMALL_DISPLAY_QUERY = '(max-width: 767.98px)'

/**
 * A base component (`extends: SmallDisplay`) with the data `smallDisplay`: always `true` on a mobile
 * device (`isMobile()`, utils/init.js), otherwise `true` while the window is narrower than
 * SMALL_DISPLAY_QUERY. It follows a change of the window size, and stays `false` where the browser
 * has no `matchMedia`.
 *
 * Unlike `isMobile()`, which tells the operating system, it is also about the room the page has, so
 * a narrow desktop window counts as small too.
 */
export default {
  name: 'SmallDisplay',
  data() {
    return {
      smallDisplay: false
    }
  },
  mounted() {
    if (isMobile()) {
      this.smallDisplay = true
      return
    }
    this.smallDisplayQuery = window.matchMedia?.(SMALL_DISPLAY_QUERY)
    if (!this.smallDisplayQuery) return
    this.onSmallDisplayChange(this.smallDisplayQuery)
    this.smallDisplayQuery.addEventListener('change', this.onSmallDisplayChange)
  },
  beforeUnmount() {
    this.smallDisplayQuery?.removeEventListener('change', this.onSmallDisplayChange)
  },
  methods: {
    onSmallDisplayChange(query) {
      this.smallDisplay = query.matches
    }
  }
}
