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

/**
 * Remembers which app was in front when the lock was engaged and decides when to bring it back.
 * Only package names are used, they are kept in memory, and never stored.
 */
class ReturnGuard(
    private val ownPackage: String,
    private val maxReturns: Int = 10,
    private val windowMs: Long = 60_000L
) {
    private var current: String? = null
    private var currentIsReturnable = false
    private val returns = ArrayDeque<Long>()

    var target: String? = null
        private set

    /** @param launchable false for system UI, keyboards, permission dialogs and similar. */
    fun onForeground(pkg: String, isHome: Boolean, launchable: Boolean) {
        if (!isHome && !launchable) return
        current = pkg
        currentIsReturnable = launchable && !isHome && pkg != ownPackage
    }

    fun onLocked() {
        target = if (currentIsReturnable) current else null
        returns.clear()
    }

    fun onUnlocked() {
        target = null
    }

    fun isAway(): Boolean = target != null && current != target

    /** Rate limited so a crashing app cannot cause an endless relaunch loop. */
    fun tryReturn(now: Long): Boolean {
        if (!isAway()) return false
        while (returns.isNotEmpty() && now - returns.first() >= windowMs) returns.removeFirst()
        if (returns.size >= maxReturns) return false
        returns.addLast(now)
        return true
    }
}
