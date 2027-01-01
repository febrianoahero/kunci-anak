/*
 * Baby Touch Lock
 * Copyright (C) 2026 Davide Micieli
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

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/**
 * Quick Settings Tile service providing 1-tap lock/unlock toggle from the notification drawer.
 */
class BabyTouchLockTileService : TileService() {

    private val handler = Handler(Looper.getMainLooper())
    private var waitingForClose = false

    private var suppressActivityStart = false

    /** Second attempt: close the panel without starting anything, so the video keeps playing. */
    private val collapseQuietly = Runnable { if (waitingForClose) collapseWithoutActivity() }

    /** Last resort: starting an activity always closes the panel but briefly pauses the video. */
    private val collapseFallback = Runnable { if (waitingForClose) collapseWithActivity() }

    /** Some devices never report that the panel closed, so do not wait forever. */
    private val lockAnyway = Runnable { lockAfterClose() }

    private fun collapseWithoutActivity() {
        val intent = Intent(this, CollapseShadeActivity::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // SystemUI closes the panel, then finds the PendingIntent cancelled and starts nothing
                val cancelled = PendingIntent.getActivity(
                    this, REQUEST_QUIET, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT
                )
                cancelled.cancel()
                startActivityAndCollapse(cancelled)
            } else {
                // The framework calls startActivity (skipped below) and then asks SystemUI to collapse
                suppressActivityStart = true
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Exception) {
        } finally {
            suppressActivityStart = false
        }
    }

    override fun startActivity(intent: Intent?) {
        if (!suppressActivityStart) super.startActivity(intent)
    }

    private fun collapseWithActivity() {
        val intent = Intent(this, CollapseShadeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        }
        try {
            startActivityAndCollapseCompat(intent)
        } catch (_: Exception) {}
    }

    private fun lockAfterClose() {
        if (!waitingForClose) return
        stopWaiting()
        val delay = resources.getInteger(R.integer.collapse_delay_long_ms).toLong()
        BabyTouchLockAccessibilityService.instance?.lock(delayMs = delay)
    }

    private fun stopWaiting() {
        waitingForClose = false
        handler.removeCallbacks(collapseQuietly)
        handler.removeCallbacks(collapseFallback)
        handler.removeCallbacks(lockAnyway)
    }

    override fun onClick() {
        super.onClick()

        val service = BabyTouchLockAccessibilityService.instance
        if (service == null) {
            updateTileState(false)
            Toast.makeText(this, LocaleHelper.wrap(this).getString(R.string.accessibility_needed_toast), Toast.LENGTH_LONG).show()
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivityAndCollapseCompat(intent)
            return
        }

        if (BabyTouchLockAccessibilityService.isLocked || service.isPendingLockActive || waitingForClose) {
            stopWaiting()
            // Unlock and remove lock overlays (or cancel pending lock)
            service.unlock()
            updateTileState(false)
        } else {
            // Lock only once the panel has closed (see onStopListening), otherwise the
            // overlay would trap the user on the Quick Settings screen.
            waitingForClose = true
            service.rememberPlayback()
            service.collapseSystemUI()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                collapseWithActivity()
            } else {
                handler.postDelayed(collapseQuietly, resources.getInteger(R.integer.collapse_quiet_ms).toLong())
                handler.postDelayed(collapseFallback, resources.getInteger(R.integer.collapse_fallback_ms).toLong())
            }
            handler.postDelayed(lockAnyway, resources.getInteger(R.integer.collapse_timeout_ms).toLong())
            updateTileState(true)
        }
    }

    /**
     * Starts activity and collapses the notification shade across different Android versions.
     */
    private fun startActivityAndCollapseCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // Android 14+
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onTileAdded() {
        super.onTileAdded()
        PreferencesManager.setTileAdded(this, true)
    }

    override fun onTileRemoved() {
        super.onTileRemoved()
        PreferencesManager.setTileAdded(this, false)
    }

    override fun onStartListening() {
        super.onStartListening()
        PreferencesManager.setTileAdded(this, true)
        activeInstance = this
        updateTileState(BabyTouchLockAccessibilityService.isLocked)
    }

    override fun onStopListening() {
        super.onStopListening()
        lockAfterClose()
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    override fun onDestroy() {
        lockAfterClose()
        super.onDestroy()
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    /**
     * Updates visual state (active/inactive) and label of the Quick Settings tile.
     */
    fun updateTileState(isActive: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = LocaleHelper.wrap(this).getString(R.string.tile_label)
        tile.updateTile()
    }

    companion object {
        private const val REQUEST_QUIET = 1
        private var activeInstance: BabyTouchLockTileService? = null

        /**
         * Requests tile UI update on the active tile instance or notifies SystemUI.
         */
        fun updateTile(context: Context, isLocked: Boolean) {
            // 1. Update active listening tile instance immediately if available
            activeInstance?.updateTileState(isLocked)

            // 2. Request SystemUI to update tile state
            try {
                requestListeningState(
                    context,
                    ComponentName(context, BabyTouchLockTileService::class.java)
                )
            } catch (_: Exception) {}
        }
    }
}

