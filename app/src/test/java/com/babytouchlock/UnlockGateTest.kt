/*
 * Kunci Anak (fork of Baby Touch Lock)
 * Copyright (C) 2027 Kunci Anak contributors
 *
 * Modified 2027 for the "Kunci Anak" fork (see PERUBAHAN.md).
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.babytouchlock

import com.babytouchlock.UnlockGate.State
import org.junit.Assert.*
import org.junit.Test

class UnlockGateTest {
    private val gate = UnlockGate(2000, 5000)

    @Test fun slideWithoutHoldIsRejected() {
        assertFalse(gate.isSlideAccepted(0, 1f))
        gate.press(0)
        assertFalse(gate.isSlideAccepted(1999, 1f))
    }

    @Test fun shortTapResets() {
        gate.press(0); gate.release(500)
        assertEquals(State.IDLE, gate.stateAt(3000))
    }

    @Test fun repeatedTapsNeverAddUp() {
        for (t in 0L..20_000L step 400) { gate.press(t); gate.release(t + 300) }
        assertEquals(State.IDLE, gate.stateAt(21_000))
    }

    @Test fun holdThenFullSlideUnlocks() {
        gate.press(0); gate.release(2100)
        assertEquals(State.ARMED, gate.stateAt(2100))
        assertFalse(gate.isSlideAccepted(3000, 0.94f))
        assertTrue(gate.isSlideAccepted(3000, 0.95f))
    }

    @Test fun armedStateExpires() {
        gate.press(0)
        assertTrue(gate.isSlideAccepted(6999, 1f))
        assertFalse(gate.isSlideAccepted(7000, 1f))
    }

    @Test fun cancelledHoldDoesNotArm() {
        gate.press(0); gate.reset()
        assertEquals(State.IDLE, gate.stateAt(2500))
    }
}
