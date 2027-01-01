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

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Floating unlock widget (Window 2 in WindowManager).
 *
 * Step 1: hold the padlock until the slider appears. Step 2: within a few seconds, put a finger on
 * the slider thumb and drag it all the way up. Timing rules live in [UnlockGate].
 */
class BabyTouchLockUnlockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var btnFloatingUnlock: TextView? = null
    private var sliderContainer: FrameLayout? = null
    private var sliderThumb: TextView? = null
    private var onUnlockConfirmed: (() -> Unit)? = null

    private val gate = UnlockGate(
        holdMs = PreferencesManager.getHoldMs(context),
        armedMs = resources.getInteger(R.integer.unlock_armed_ms).toLong()
    )
    private val armRunnable = Runnable { showSliderIfArmed() }
    private val expireRunnable = Runnable { resetToInitialState() }

    init {
        isFocusable = false
        isFocusableInTouchMode = false
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        btnFloatingUnlock = findViewById(R.id.btn_floating_unlock)
        sliderContainer = findViewById(R.id.slider_container)
        sliderThumb = findViewById(R.id.slider_thumb)
        setupHoldListener()
        setupSlideListener()
    }

    /** Registers a callback invoked when both unlock steps are completed. */
    fun setOnUnlockConfirmedListener(listener: () -> Unit) {
        this.onUnlockConfirmed = listener
    }

    /** Resets the widget to its collapsed state showing only the padlock. */
    fun resetToInitialState() {
        removeCallbacks(armRunnable)
        removeCallbacks(expireRunnable)
        gate.reset()
        sliderThumb?.animate()?.cancel()
        btnFloatingUnlock?.visibility = View.VISIBLE
        btnFloatingUnlock?.alpha = ALPHA_IDLE
        sliderContainer?.visibility = View.GONE
        sliderThumb?.translationY = 0f
        sliderThumb?.text = context.getString(R.string.lock_icon_locked)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(armRunnable)
        removeCallbacks(expireRunnable)
        super.onDetachedFromWindow()
    }

    private fun showSliderIfArmed() {
        if (gate.stateAt(SystemClock.uptimeMillis()) != UnlockGate.State.ARMED) return
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        btnFloatingUnlock?.visibility = View.GONE
        sliderContainer?.visibility = View.VISIBLE
        postDelayed(expireRunnable, gate.armedMs)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupHoldListener() {
        btnFloatingUnlock?.setOnTouchListener { view, event ->
            val now = SystemClock.uptimeMillis()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    gate.press(now)
                    view.alpha = ALPHA_HOLDING
                    postDelayed(armRunnable, gate.holdMs)
                }

                MotionEvent.ACTION_MOVE -> {
                    val inside = event.x >= 0 && event.y >= 0 && event.x < view.width && event.y < view.height
                    if (!inside) cancelHold(now)
                }

                // Several fingers on the padlock look like a child's palm, not a deliberate hold
                MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> cancelHold(now)
            }
            true
        }
    }

    private fun cancelHold(now: Long) {
        // Once armed the slider is showing, so lifting or moving the holding finger is expected
        if (gate.stateAt(now) == UnlockGate.State.ARMED) return
        resetToInitialState()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSlideListener() {
        var startY = 0f
        var travel = 0f
        var confirmed = false

        // Touches on the track itself do nothing; the drag must start on the thumb
        sliderContainer?.setOnTouchListener { _, _ -> true }
        sliderThumb?.setOnTouchListener { thumb, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    thumb.animate().cancel()
                    thumb.translationY = 0f
                    startY = event.rawY
                    travel = thumb.top.toFloat() - (sliderContainer?.paddingTop ?: 0)
                    confirmed = false
                }

                MotionEvent.ACTION_MOVE -> if (!confirmed && travel > 0f) {
                    val offset = (event.rawY - startY).coerceIn(-travel, 0f)
                    thumb.translationY = offset
                    if (gate.isSlideAccepted(SystemClock.uptimeMillis(), -offset / travel)) {
                        confirmed = true
                        removeCallbacks(expireRunnable)
                        sliderThumb?.text = context.getString(R.string.lock_icon_unlocked)
                        onUnlockConfirmed?.invoke()
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!confirmed) {
                    thumb.animate()
                        .translationY(0f)
                        .setDuration(resources.getInteger(R.integer.slider_reset_anim_duration_ms).toLong())
                        .start()
                }
            }
            true
        }
    }

    companion object {
        private const val ALPHA_IDLE = 0.5f
        private const val ALPHA_HOLDING = 1f
    }
}
