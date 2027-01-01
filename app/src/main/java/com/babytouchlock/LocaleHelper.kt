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

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Applies the in-app language choice. An empty code follows the system language. */
object LocaleHelper {
    const val SYSTEM = ""
    val CODES = arrayOf(SYSTEM, "in", "en") // "in" is Android's resource code for Indonesian

    fun wrap(base: Context): Context {
        val code = PreferencesManager.getLanguage(base)
        if (code == SYSTEM) return base
        val override = Configuration().apply { setLocale(Locale(code)) }
        return base.createConfigurationContext(override)
    }
}
