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
 * Two-step unlock: hold the padlock for [holdMs], then finish a full slide within [armedMs].
 * Pure logic with caller-supplied timestamps, so it can be unit tested.
 */
class UnlockGate(val holdMs: Long, val armedMs: Long) {
    enum class State { IDLE, HOLDING, ARMED }

    private var state = State.IDLE
    private var since = 0L

    fun press(now: Long) {
        if (stateAt(now) == State.IDLE) {
            state = State.HOLDING
            since = now
        }
    }

    /** Lifting early cancels the hold; lifting once armed is expected and keeps it armed. */
    fun release(now: Long) {
        if (stateAt(now) == State.HOLDING) reset()
    }

    fun reset() {
        state = State.IDLE
    }

    fun stateAt(now: Long): State {
        if (state == State.HOLDING && now - since >= holdMs) {
            state = State.ARMED
            since += holdMs
        }
        if (state == State.ARMED && now - since >= armedMs) state = State.IDLE
        return state
    }

    fun isSlideAccepted(now: Long, progress: Float): Boolean =
        stateAt(now) == State.ARMED && progress >= REQUIRED_PROGRESS

    companion object {
        const val REQUIRED_PROGRESS = 0.95f
    }
}
