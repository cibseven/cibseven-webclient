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
import { describe, it, expect, beforeEach, afterEach } from 'vitest'
import { keyboardOnlyFocusRing, POINTER_FOCUS_CLASS } from '@/utils/canvasFocus.js'

describe('keyboardOnlyFocusRing', () => {
  let container, canvas, outside, stop

  beforeEach(() => {
    container = document.createElement('div')
    canvas = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
    canvas.setAttribute('tabindex', '0')
    container.appendChild(canvas)
    outside = document.createElement('button')
    document.body.append(container, outside)
    stop = keyboardOnlyFocusRing(container)
  })

  afterEach(() => {
    stop()
    container.remove()
    outside.remove()
  })

  const pointerDown = () => canvas.dispatchEvent(new Event('pointerdown', { bubbles: true }))
  const keyDown = key => canvas.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }))
  const focusOut = relatedTarget => canvas.dispatchEvent(new FocusEvent('focusout', { bubbles: true, relatedTarget }))
  const hidesRing = () => container.classList.contains(POINTER_FOCUS_CLASS)

  it('does not hide the ring of a canvas focused with the keyboard', () => {
    canvas.focus()

    expect(hidesRing()).toBe(false)
  })

  it('hides the ring once the canvas is clicked', () => {
    pointerDown()

    expect(hidesRing()).toBe(true)
  })

  it('shows the ring again when a key is pressed on the canvas', () => {
    pointerDown()
    keyDown('ArrowLeft')

    expect(hidesRing()).toBe(false)
  })

  /** Ctrl with the wheel zooms, a mouse gesture: it must not bring the ring back. */
  it.each(['Control', 'Shift', 'Alt', 'Meta'])('keeps the ring hidden when only %s is pressed', key => {
    pointerDown()
    keyDown(key)

    expect(hidesRing()).toBe(true)
  })

  it('forgets the click when the focus leaves the diagram, so tabbing back in shows the ring', () => {
    pointerDown()
    focusOut(outside)

    expect(hidesRing()).toBe(false)
  })

  it('keeps the ring hidden while the focus moves within the diagram', () => {
    const overlay = document.createElement('button')
    container.appendChild(overlay)
    pointerDown()
    focusOut(overlay)

    expect(hidesRing()).toBe(true)
  })

  it('stops watching and clears the mark when stopped', () => {
    pointerDown()
    stop()

    expect(hidesRing()).toBe(false)
    pointerDown()
    expect(hidesRing()).toBe(false)
  })
})
