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

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import android.widget.Toast

/**
 * Core Accessibility Service providing touch and hardware key interception.
 *
 * Manages two overlay windows:
 * 1. Full-screen transparent barrier ([BabyTouchLockBackgroundView]) that blocks touches and system gestures.
 * 2. Floating unlock widget ([BabyTouchLockUnlockView]) that provides the hold-then-slide unlock mechanism.
 */
class BabyTouchLockAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null

    // Window 1: Full-screen background barrier (blocks touch and edge navigation gestures)
    private var backgroundView: BabyTouchLockBackgroundView? = null
    private var backgroundViewLayoutParams: WindowManager.LayoutParams? = null

    // Window 2: Floating unlock widget with vertical slider (FLAG_NOT_FOCUSABLE)
    private var unlockView: BabyTouchLockUnlockView? = null
    private var unlockViewLayoutParams: WindowManager.LayoutParams? = null

    // Window 3: PIN pad shown after the slider is completed (only when PIN protection is enabled).
    // The same instance is reused for the whole lock session so failed-attempt lockout persists.
    private var pinPadView: PinPadView? = null
    private var pinPadAttached = false

    // Window 4: non-touchable card with unlock instructions, shown briefly after locking
    private var guideView: TextView? = null
    private val hideGuideRunnable = Runnable { removeGuide() }

    private val returnGuard by lazy { ReturnGuard(packageName) }
    private var homePackages: Set<String> = emptySet()

    /** Reopens the locked app, then checks again in case the system delayed or refused the launch. */
    private val returnRunnable = object : Runnable {
        override fun run() {
            if (!isLocked || !PreferencesManager.isAutoReturnEnabled(this@BabyTouchLockAccessibilityService)) return
            if (!returnGuard.tryReturn(SystemClock.elapsedRealtime())) return
            val target = returnGuard.target ?: return
            try {
                packageManager.getLaunchIntentForPackage(target)?.let { startActivity(it) }
            } catch (_: Exception) {}
            handler.postDelayed(this, resources.getInteger(R.integer.return_retry_ms).toLong())
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    private var wasPlaying = false
    private val resumeRunnable = Runnable { resumePlaybackIfPaused() }

    /** Called when the tile is tapped, before closing the panel can disturb the video. */
    fun rememberPlayback() {
        wasPlaying = getSystemService(AudioManager::class.java)?.isMusicActive == true
    }

    /** MEDIA_PLAY never pauses, so sending it while the video is already starting is harmless. */
    private fun resumePlaybackIfPaused() {
        val audio = getSystemService(AudioManager::class.java) ?: return
        if (!isLocked || !wasPlaying || audio.isMusicActive) return
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
    }

    private var pendingLockRunnable: Runnable? = null

    val isPendingLockActive: Boolean
        get() = pendingLockRunnable != null

    /**
     * BroadcastReceiver listening for screen-off events to immediately wake the display if enabled.
     */
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && isLocked) {
                if (PreferencesManager.isAutoWakePowerEnabled(this@BabyTouchLockAccessibilityService)) {
                    // Screen turned off: trigger immediate wake-up via WakeUpActivity
                    wakeScreenUp()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenStateReceiver, filter)
        }
        homePackages = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }.toSet()

        BabyTouchLockTileService.updateTile(this, isLocked)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        pendingLockRunnable?.let { handler.removeCallbacks(it) }
        pendingLockRunnable = null
        if (isLocked) {
            unlock()
        }
        BabyTouchLockTileService.updateTile(this, false)
        instance = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Only window changes are delivered, and only the package and class name are used.
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // The shade opened (or never closed) while locked: close it, but leave the system lock screen alone
        if (isLocked && pkg == SYSTEM_UI_PACKAGE &&
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true
        ) {
            collapseSystemUI()
        }
        // Ignore this app's own overlays and trampoline activities
        if (pkg == packageName && event.className?.toString() != MainActivity::class.java.name) return

        val launchable = try {
            packageManager.getLaunchIntentForPackage(pkg) != null
        } catch (_: Exception) {
            false
        }
        returnGuard.onForeground(pkg, pkg in homePackages, launchable)

        if (isLocked) {
            handler.removeCallbacks(returnRunnable)
            if (returnGuard.isAway()) {
                handler.postDelayed(returnRunnable, resources.getInteger(R.integer.return_delay_ms).toLong())
            }
        }
    }

    override fun onDestroy() {
        pendingLockRunnable?.let { handler.removeCallbacks(it) }
        pendingLockRunnable = null
        if (isLocked) {
            unlock()
        }
        BabyTouchLockTileService.updateTile(this, false)
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (_: Exception) {}
        instance = null
        super.onDestroy()
    }

    /**
     * Activates the touch lock overlay windows, optionally after a specified delay.
     *
     * @param delayMs Delay in milliseconds before showing the lock windows.
     *                Useful when triggered from Quick Settings to allow the notification shade
     *                to finish its collapse animation smoothly.
     */
    fun lock(delayMs: Long = 0L) {
        pendingLockRunnable?.let { handler.removeCallbacks(it) }
        pendingLockRunnable = null

        if (delayMs <= 0L) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                showLockWindows()
            } else {
                handler.post { showLockWindows() }
            }
        } else {
            val runnable = Runnable {
                pendingLockRunnable = null
                showLockWindows()
            }
            pendingLockRunnable = runnable
            handler.postDelayed(runnable, delayMs)
        }
    }

    /**
     * Deactivates the touch lock overlay windows and provides haptic feedback.
     */
    fun unlock() {
        wasPlaying = false
        pendingLockRunnable?.let { handler.removeCallbacks(it) }
        pendingLockRunnable = null

        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideLockWindows()
        } else {
            handler.post { hideLockWindows() }
        }
    }

    /**
     * Closes the notification shade / Quick Settings drawer across all Android versions.
     * Uses Android 12+ (API 31+) Global Action, or StatusBarManager reflection / broadcast on Android 11 and below.
     */
    fun collapseSystemUI() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            } else {
                // 1. Try reflection on StatusBarManager.collapsePanels (supported on Android <= 11)
                try {
                    val statusBarManager = getSystemService("statusbar")
                    val collapseMethod = Class.forName("android.app.StatusBarManager")
                        .getMethod("collapsePanels")
                    collapseMethod.isAccessible = true
                    collapseMethod.invoke(statusBarManager)
                } catch (_: Exception) {}

                // 2. Broadcast fallback for legacy AOSP builds
                try {
                    @Suppress("DEPRECATION")
                    val closeIntent = Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
                    sendBroadcast(closeIntent)
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("InflateParams")
    private fun showLockWindows() {
        if (isLocked) return
        isLocked = true
        returnGuard.onLocked()
        BabyTouchLockTileService.updateTile(this, true)

        val wm = windowManager ?: (getSystemService(WINDOW_SERVICE) as WindowManager).also { windowManager = it }

        // Proactively collapse notification shade if opened from Quick Settings tile
        collapseSystemUI()
        val shortDelay = resources.getInteger(R.integer.collapse_delay_short_ms).toLong()
        val longDelay = resources.getInteger(R.integer.collapse_delay_long_ms).toLong()
        handler.postDelayed({ collapseSystemUI() }, shortDelay)
        handler.postDelayed({ collapseSystemUI() }, longDelay)

        // Calculate exact display bounds
        val displaySize = getRealDisplaySize(wm)

        // ==========================================
        // Window 1: Full-screen background barrier
        // ==========================================
        backgroundViewLayoutParams = WindowManager.LayoutParams(
            displaySize.x,
            displaySize.y,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    LEGACY_FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )

        backgroundView = BabyTouchLockBackgroundView(this) {
            collapseSystemUI()
        }

        // ==========================================
        // Window 2: Floating unlock slider widget
        // ==========================================
        val localized = LocaleHelper.wrap(this)
        val inflater = LayoutInflater.from(localized)
        unlockView = inflater.inflate(R.layout.view_baby_touch_lock_unlock, null) as BabyTouchLockUnlockView
        unlockView?.setOnUnlockConfirmedListener {
            if (PreferencesManager.isPinEnabled(this)) {
                showPinPad()
            } else {
                unlock()
            }
        }
        unlockView?.resetToInitialState()

        unlockViewLayoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    LEGACY_FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = CORNER_GRAVITY[PreferencesManager.getCorner(this@BabyTouchLockAccessibilityService)]
            x = resources.getDimensionPixelSize(R.dimen.floating_unlock_margin_x)
            y = resources.getDimensionPixelSize(R.dimen.floating_unlock_margin_y)
        }

        try {
            wm.addView(backgroundView, backgroundViewLayoutParams)
            wm.addView(unlockView, unlockViewLayoutParams)
            backgroundView?.requestApplyInsets()
        } catch (_: Exception) {}

        if (PreferencesManager.isGuideEnabled(this)) showGuide(localized)

        // Audio is reported as active for a moment after a pause, so check more than once
        if (wasPlaying) {
            for (delay in resources.getIntArray(R.array.resume_check_ms)) handler.postDelayed(resumeRunnable, delay.toLong())
        }
    }

    private fun showGuide(localized: Context) {
        val density = resources.displayMetrics.density
        val corner = localized.resources.getStringArray(R.array.corner_names)[PreferencesManager.getCorner(this)]
        val hold = localized.resources.getStringArray(R.array.hold_names)[PreferencesManager.getHold(this)]
        val padding = (20 * density).toInt()
        val view = TextView(localized).apply {
            text = localized.getString(R.string.lock_guide, corner, hold)
            textSize = 18f
            gravity = Gravity.CENTER
            maxWidth = (420 * density).toInt()
            setTextColor(getColor(R.color.white))
            setBackgroundResource(R.drawable.bg_pin_pad)
            setPadding(padding, padding, padding, padding)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        try {
            windowManager?.addView(view, params)
            guideView = view
            handler.postDelayed(hideGuideRunnable, resources.getInteger(R.integer.guide_duration_ms).toLong())
        } catch (_: Exception) {}
    }

    private fun removeGuide() {
        handler.removeCallbacks(hideGuideRunnable)
        guideView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {}
        }
        guideView = null
    }

    /**
     * Shows the PIN pad overlay (Window 3) on top of the lock windows. The floating slider
     * is hidden while the PIN pad is visible and restored if the PIN entry is cancelled.
     */
    @SuppressLint("InflateParams")
    private fun showPinPad() {
        if (!isLocked || pinPadAttached) return
        val wm = windowManager ?: return

        val pad = pinPadView ?: (LayoutInflater.from(LocaleHelper.wrap(this))
            .inflate(R.layout.view_pin_pad, null) as PinPadView).also { pad ->
            pad.setCallbacks(
                verifier = { pin -> PreferencesManager.verifyPin(this, pin) },
                onSuccess = { unlock() },
                onCancel = { hidePinPad() }
            )
            pinPadView = pad
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            pad.prepareForDisplay()
            wm.addView(pad, params)
            pinPadAttached = true
            unlockView?.visibility = View.GONE
        } catch (_: Exception) {
            pad.stopTimers()
            unlockView?.resetToInitialState()
        }
    }

    /**
     * Removes the PIN pad overlay and restores the floating slider in its collapsed state.
     */
    private fun hidePinPad() {
        removePinPadWindow()
        unlockView?.visibility = View.VISIBLE
        unlockView?.resetToInitialState()
    }

    private fun removePinPadWindow() {
        val pad = pinPadView ?: return
        pad.stopTimers()
        if (pinPadAttached) {
            try {
                windowManager?.removeView(pad)
            } catch (_: Exception) {}
            pinPadAttached = false
        }
    }

    private fun hideLockWindows() {
        if (!isLocked) return
        isLocked = false
        BabyTouchLockTileService.updateTile(this, false)

        removePinPadWindow()
        pinPadView = null
        removeGuide()
        handler.removeCallbacks(returnRunnable)
        handler.removeCallbacks(resumeRunnable)
        wasPlaying = false
        returnGuard.onUnlocked()

        val wm = windowManager
        if (wm != null) {
            if (unlockView != null) {
                try {
                    wm.removeView(unlockView)
                } catch (_: Exception) {}
                unlockView = null
                unlockViewLayoutParams = null
            }
            if (backgroundView != null) {
                try {
                    wm.removeView(backgroundView)
                } catch (_: Exception) {}
                backgroundView = null
                backgroundViewLayoutParams = null
            }
        }

        vibrateFeedback()
        Toast.makeText(applicationContext, LocaleHelper.wrap(this).getString(R.string.unlocked_toast), Toast.LENGTH_SHORT).show()
    }

    /**
     * Returns the full physical display size (including system bar areas).
     * Uses [WindowManager.getCurrentWindowMetrics] on Android 11+ and [DisplayManager] below,
     * avoiding the deprecated [WindowManager.getDefaultDisplay].
     */
    private fun getRealDisplaySize(wm: WindowManager): Point {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            return Point(bounds.width(), bounds.height())
        }
        val size = Point()
        val displayManager = getSystemService(DisplayManager::class.java)
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        // Display.getRealSize is only deprecated from API 31; this branch runs on API 26-29 only.
        @Suppress("DEPRECATION")
        display?.getRealSize(size)
        return size
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val wm = windowManager ?: return
        val bg = backgroundView ?: return
        val bgParams = backgroundViewLayoutParams ?: return

        val displaySize = getRealDisplaySize(wm)
        bgParams.width = displaySize.x
        bgParams.height = displaySize.y

        if (isLocked) {
            try {
                wm.updateViewLayout(bg, bgParams)
                if (unlockView != null && unlockViewLayoutParams != null) {
                    wm.updateViewLayout(unlockView, unlockViewLayoutParams)
                }
                bg.requestApplyInsets()
            } catch (_: Exception) {}
        }
    }

    private fun wakeScreenUp() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val timeout = resources.getInteger(R.integer.screen_wake_lock_timeout_ms).toLong()
            val tag = getString(R.string.wake_lock_service_tag)
            @Suppress("DEPRECATION")
            val wakeLock = powerManager?.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        android.os.PowerManager.ON_AFTER_RELEASE,
                tag
            )
            wakeLock?.acquire(timeout)
        } catch (_: Exception) {}

        try {
            val wakeIntent = Intent(this, WakeUpActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            }
            startActivity(wakeIntent)
        } catch (_: Exception) {}
    }

    private fun vibrateFeedback() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
        if (vibrator != null && vibrator.hasVibrator()) {
            val duration = resources.getInteger(R.integer.vibration_feedback_duration_ms).toLong()
            vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!isLocked) {
            return super.onKeyEvent(event)
        }

        val blockVolume = PreferencesManager.isBlockVolumeEnabled(this)

        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_MUTE -> {
                return if (blockVolume) true else super.onKeyEvent(event)
            }

            KeyEvent.KEYCODE_POWER -> {
                if (PreferencesManager.isAutoWakePowerEnabled(this)) {
                    wakeScreenUp()
                    return true
                }
                return false
            }

            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_APP_SWITCH -> {
                return true
            }
        }

        return super.onKeyEvent(event)
    }

    companion object {
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        /** Same order as R.array.corner_names. */
        private val CORNER_GRAVITY = intArrayOf(
            Gravity.BOTTOM or Gravity.RIGHT,
            Gravity.BOTTOM or Gravity.LEFT,
            Gravity.TOP or Gravity.RIGHT,
            Gravity.TOP or Gravity.LEFT
        )

        /**
         * FLAG_FULLSCREEN is deprecated since API 30 in favor of WindowInsetsController.hide(statusBars()),
         * but that API only works for windows that own system-bar control (focused app windows).
         * These overlays are non-focusable accessibility windows, so the legacy flag is still the only
         * way to request fullscreen layout for them, and it is still honored by the framework.
         * It helps keep the status bar / notification shade from being pulled down while locked.
         */
        @Suppress("DEPRECATION")
        private const val LEGACY_FLAG_FULLSCREEN = WindowManager.LayoutParams.FLAG_FULLSCREEN

        var instance: BabyTouchLockAccessibilityService? = null
        var isLocked = false
    }
}
