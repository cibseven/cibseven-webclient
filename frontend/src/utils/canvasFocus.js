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

/** Set on the container while the diagram canvas was focused with the pointer (see main.css). */
export const POINTER_FOCUS_CLASS = 'pointer-focus'

// Pressed for mouse gestures too, e.g. Ctrl with the wheel to zoom
const MODIFIER_KEYS = ['Control', 'Shift', 'Alt', 'Meta']

/**
 * diagram-js focuses its canvas by script on every mousedown, and browsers then draw the same
 * focus ring as for keyboard focus, each in its own colour. While the canvas was focused with the
 * pointer, this marks the container so that the ring is hidden until a key is pressed or the focus
 * leaves the diagram.
 *
 * @param {HTMLElement} container the element the viewer was created in
 * @returns {() => void} removes the listeners
 */
export function keyboardOnlyFocusRing(container) {
  const byPointer = () => container.classList.add(POINTER_FOCUS_CLASS)
  const byKeyboard = () => container.classList.remove(POINTER_FOCUS_CLASS)
  const onKeydown = event => {
    if (!MODIFIER_KEYS.includes(event.key)) byKeyboard()
  }
  const onFocusout = event => {
    if (!container.contains(event.relatedTarget)) byKeyboard()
  }
  // Capture, so the mark is set before diagram-js moves the focus
  container.addEventListener('pointerdown', byPointer, true)
  container.addEventListener('keydown', onKeydown, true)
  container.addEventListener('focusout', onFocusout)
  return () => {
    container.removeEventListener('pointerdown', byPointer, true)
    container.removeEventListener('keydown', onKeydown, true)
    container.removeEventListener('focusout', onFocusout)
    byKeyboard()
  }
}
