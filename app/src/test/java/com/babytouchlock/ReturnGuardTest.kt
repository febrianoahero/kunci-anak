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

import org.junit.Assert.*
import org.junit.Test

class ReturnGuardTest {
    private val g = ReturnGuard("own", maxReturns = 3, windowMs = 1000)
    private fun app(p: String) = g.onForeground(p, isHome = false, launchable = true)
    private fun home() = g.onForeground("home", isHome = true, launchable = false)
    private fun system() = g.onForeground("systemui", isHome = false, launchable = false)

    @Test fun returnsToAppThatWasLocked() {
        app("kids"); system(); g.onLocked()
        assertEquals("kids", g.target)
        assertFalse(g.isAway())
        home()
        assertTrue(g.tryReturn(0))
        app("kids")
        assertFalse(g.tryReturn(1))
    }

    @Test fun returnsFromAnotherApp() {
        app("kids"); g.onLocked(); app("store")
        assertTrue(g.tryReturn(0))
    }

    @Test fun systemWindowsAreIgnored() {
        app("kids"); g.onLocked(); system()
        assertFalse(g.tryReturn(0))
    }

    @Test fun noTargetFromHomeOwnAppOrUnknown() {
        g.onLocked(); assertNull(g.target)
        home(); g.onLocked(); assertNull(g.target)
        app("own"); g.onLocked(); assertNull(g.target)
        app("kids"); assertFalse(g.tryReturn(0))
    }

    @Test fun nothingHappensAfterUnlock() {
        app("kids"); g.onLocked(); g.onUnlocked(); home()
        assertFalse(g.tryReturn(0))
    }

    @Test fun relaunchLoopIsLimited() {
        app("kids"); g.onLocked(); home()
        repeat(3) { assertTrue(g.tryReturn(0)) }
        assertFalse(g.tryReturn(999))
        assertTrue(g.tryReturn(1000))
    }
}
