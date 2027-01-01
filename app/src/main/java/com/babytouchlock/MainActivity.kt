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

import android.app.Activity
import android.app.AlertDialog
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Main Activity providing the configuration dashboard, accessibility permission setup,
 * Quick Settings tile shortcut helper, and lock testing.
 */
class MainActivity : Activity() {

    private val switchPin by lazy { findViewById<Switch>(R.id.switch_require_pin) }
    private val tvChangePin by lazy { findViewById<TextView>(R.id.tv_change_pin) }
    private val btnAddQsTile by lazy { findViewById<Button>(R.id.btn_add_qs_tile) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindSwitch(
            R.id.switch_block_volume, R.string.volume_lock_switch_label,
            PreferencesManager.isBlockVolumeEnabled(this)
        ) { PreferencesManager.setBlockVolumeEnabled(this, it) }
        bindSwitch(
            R.id.switch_auto_wake_power, R.string.power_lock_switch_label,
            PreferencesManager.isAutoWakePowerEnabled(this)
        ) { PreferencesManager.setAutoWakePowerEnabled(this, it) }
        bindSwitch(
            R.id.switch_auto_return, R.string.return_switch_label,
            PreferencesManager.isAutoReturnEnabled(this)
        ) { PreferencesManager.setAutoReturnEnabled(this, it) }
        bindSwitch(
            R.id.switch_show_guide, R.string.guide_switch_label,
            PreferencesManager.isGuideEnabled(this)
        ) { PreferencesManager.setGuideEnabled(this, it) }
        setupUnlockPickers()
        setupLanguagePicker()
        setupPinSwitch()
        setupButtons()
        checkPermissionsUI()
    }

    override fun onResume() {
        super.onResume()
        checkPermissionsUI()
    }

    private fun bindSwitch(id: Int, labelRes: Int, initial: Boolean, save: (Boolean) -> Unit) {
        findViewById<Switch>(id).apply {
            isSaveEnabled = false
            isChecked = initial
            setOnCheckedChangeListener { _, isChecked ->
                save(isChecked)
                showSettingToast(labelRes, isChecked)
            }
        }
    }

    private fun setupUnlockPickers() {
        val names = resources.getStringArray(R.array.corner_names)
        val value = findViewById<TextView>(R.id.tv_corner_value)
        val holds = resources.getStringArray(R.array.hold_names)
        val holdValue = findViewById<TextView>(R.id.tv_hold_value)
        val guide = findViewById<TextView>(R.id.tv_unlock_guide)
        fun refresh() {
            val name = names[PreferencesManager.getCorner(this)]
            value.text = name
            val hold = holds[PreferencesManager.getHold(this)]
            holdValue.text = hold
            guide.text = getString(R.string.guide_deactivate_desc, name, hold)
        }
        refresh()
        findViewById<View>(R.id.row_corner).setOnClickListener {
            showChoice(R.string.corner_label, names, PreferencesManager.getCorner(this)) { index ->
                PreferencesManager.setCorner(this, index)
                refresh()
            }
        }
        findViewById<View>(R.id.row_hold).setOnClickListener {
            showChoice(R.string.hold_label, holds, PreferencesManager.getHold(this)) { index ->
                PreferencesManager.setHold(this, index)
                refresh()
            }
        }
    }

    private fun setupLanguagePicker() {
        val names = arrayOf(getString(R.string.language_system), "Bahasa Indonesia", "English")
        val current = LocaleHelper.CODES.indexOf(PreferencesManager.getLanguage(this)).coerceAtLeast(0)
        findViewById<TextView>(R.id.tv_language_value).text = names[current]
        findViewById<View>(R.id.row_language).setOnClickListener {
            showChoice(R.string.language_label, names, current) { index ->
                PreferencesManager.setLanguage(this, LocaleHelper.CODES[index])
                recreate()
            }
        }
    }

    private fun showChoice(titleRes: Int, names: Array<String>, selected: Int, onPicked: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setSingleChoiceItems(names, selected) { dialog, index ->
                dialog.dismiss()
                onPicked(index)
            }
            .setNegativeButton(R.string.dialog_consent_cancel, null)
            .show()
    }

    private val pinSwitchListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        // Revert the visual state until the dialog flow confirms the change
        setPinSwitchChecked(!isChecked)
        if (isChecked) {
            showSetPinDialog(isChange = false)
        } else {
            showVerifyPinDialog {
                PreferencesManager.clearPin(this)
                updatePinUI()
                showSettingToast(R.string.pin_switch_label, false)
            }
        }
    }

    private fun setupPinSwitch() {
        switchPin.isSaveEnabled = false
        updatePinUI()
        switchPin.setOnCheckedChangeListener(pinSwitchListener)
        tvChangePin.setOnClickListener {
            showVerifyPinDialog { showSetPinDialog(isChange = true) }
        }
    }

    private fun setPinSwitchChecked(checked: Boolean) {
        switchPin.setOnCheckedChangeListener(null)
        switchPin.isChecked = checked
        switchPin.setOnCheckedChangeListener(pinSwitchListener)
    }

    private fun updatePinUI() {
        val enabled = PreferencesManager.isPinEnabled(this)
        setPinSwitchChecked(enabled)
        tvChangePin.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun showSettingToast(labelRes: Int, isOn: Boolean) {
        val state = getString(if (isOn) R.string.state_on else R.string.state_off)
        val msg = getString(R.string.setting_state_format, getString(labelRes), state)
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /**
     * Prompts for a new PIN (entered twice) and stores it on success.
     */
    private fun showSetPinDialog(isChange: Boolean) {
        val form = layoutInflater.inflate(R.layout.dialog_pin_input, null)
        val etPin = form.findViewById<EditText>(R.id.et_pin)
        val etPinConfirm = form.findViewById<EditText>(R.id.et_pin_confirm)
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (isChange) R.string.pin_change_dialog_title else R.string.pin_set_dialog_title)
            .setMessage(getString(R.string.pin_set_dialog_message, PreferencesManager.PIN_MIN_LENGTH, PreferencesManager.PIN_MAX_LENGTH))
            .setView(form)
            .setPositiveButton(R.string.pin_save, null)
            .setNegativeButton(R.string.dialog_consent_cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = etPin.text?.toString().orEmpty()
                val confirm = etPinConfirm.text?.toString().orEmpty()
                etPin.error = null
                etPinConfirm.error = null

                when {
                    pin.length !in PreferencesManager.PIN_MIN_LENGTH..PreferencesManager.PIN_MAX_LENGTH ||
                            !pin.all { it in '0'..'9' } -> {
                        etPin.error = getString(
                            R.string.pin_error_length,
                            PreferencesManager.PIN_MIN_LENGTH,
                            PreferencesManager.PIN_MAX_LENGTH
                        )
                    }
                    pin != confirm -> {
                        etPinConfirm.error = getString(R.string.pin_error_mismatch)
                    }
                    else -> {
                        PreferencesManager.setPin(this, pin)
                        updatePinUI()
                        if (isChange) {
                            Toast.makeText(this, R.string.pin_changed_toast, Toast.LENGTH_SHORT).show()
                        } else {
                            showSettingToast(R.string.pin_switch_label, true)
                        }
                        dialog.dismiss()
                    }
                }
            }
        }
        dialog.show()
        etPin.requestFocus()
    }

    /**
     * Asks for the current PIN before allowing it to be disabled or changed.
     */
    private fun showVerifyPinDialog(onVerified: () -> Unit) {
        val form = layoutInflater.inflate(R.layout.dialog_pin_input, null)
        val etPin = form.findViewById<EditText>(R.id.et_pin)
        val etPinConfirm = form.findViewById<EditText>(R.id.et_pin_confirm)
        etPinConfirm.visibility = View.GONE
        etPin.setHint(R.string.pin_current_hint)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.pin_verify_dialog_title)
            .setView(form)
            .setPositiveButton(R.string.pin_confirm, null)
            .setNegativeButton(R.string.dialog_consent_cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = etPin.text?.toString().orEmpty()
                if (PreferencesManager.verifyPin(this, pin)) {
                    dialog.dismiss()
                    onVerified()
                } else {
                    etPin.text = null
                    etPin.error = getString(R.string.pin_wrong)
                }
            }
        }
        dialog.show()
        etPin.requestFocus()
    }

    private fun setupButtons() {
        // Prominent Disclosure before navigating to system accessibility settings
        findViewById<Button>(R.id.btn_grant_accessibility).setOnClickListener {
            showAccessibilityConsentDialog()
        }

        findViewById<View>(R.id.tv_privacy_info).setOnClickListener {
            showPrivacyDisclosureDialog()
        }

        btnAddQsTile.setOnClickListener {
            if (PreferencesManager.isTileAdded(this)) {
                Toast.makeText(this, R.string.tile_already_present, Toast.LENGTH_SHORT).show()
                updateTileButtonUI()
                return@setOnClickListener
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val statusBarManager = getSystemService(StatusBarManager::class.java)
                val componentName = ComponentName(this, BabyTouchLockTileService::class.java)
                val icon = Icon.createWithResource(this, R.drawable.ic_baby_touch_lock)
                statusBarManager?.requestAddTileService(
                    componentName,
                    getString(R.string.tile_label),
                    icon,
                    mainExecutor
                ) { result ->
                    when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> {
                            PreferencesManager.setTileAdded(this, true)
                            updateTileButtonUI()
                            Toast.makeText(this, R.string.tile_added_success, Toast.LENGTH_SHORT).show()
                        }
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> {
                            PreferencesManager.setTileAdded(this, true)
                            updateTileButtonUI()
                            Toast.makeText(this, R.string.tile_already_present, Toast.LENGTH_SHORT).show()
                        }
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> {
                            // User cancelled the prompt
                        }
                    }
                }
            } else {
                // Show step-by-step manual guide dialog for Android 12 and below
                showManualAddGuideDialog()
            }
        }

        findViewById<View>(R.id.btn_test_lock).setOnClickListener {
            val service = BabyTouchLockAccessibilityService.instance
            if (service == null) {
                Toast.makeText(this, R.string.accessibility_needed_toast, Toast.LENGTH_LONG).show()
                showAccessibilityConsentDialog()
                return@setOnClickListener
            }

            service.lock()
            moveTaskToBack(true)
        }
    }

    /**
     * Prominent Disclosure Dialog compliant with Google Play Store & F-Droid policies:
     * - Discloses required permissions and privacy guarantees prior to activation.
     * - Requests explicit user consent before opening Android Accessibility Settings.
     */
    private fun showAccessibilityConsentDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.disclosure_dialog_title)
            .setIcon(R.drawable.ic_status_shield)
            .setMessage(R.string.disclosure_dialog_text)
            .setPositiveButton(R.string.dialog_consent_agree) { dialog, _ ->
                dialog.dismiss()
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                startActivity(intent)
            }
            .setNegativeButton(R.string.dialog_consent_cancel) { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun showPrivacyDisclosureDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.disclosure_dialog_title)
            .setIcon(R.drawable.ic_status_shield)
            .setMessage(R.string.disclosure_dialog_text)
            .setPositiveButton(R.string.dialog_ok) { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun showManualAddGuideDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.manual_add_dialog_title)
            .setIcon(R.drawable.ic_baby_touch_lock)
            .setMessage(R.string.manual_add_dialog_message)
            .setPositiveButton(R.string.dialog_ok) { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun checkPermissionsUI() {
        val active = BabyTouchLockAccessibilityService.instance != null
        val textColor = getColor(if (active) R.color.status_ok_text else R.color.status_warning_text)

        (findViewById<View>(R.id.card_status).background.mutate() as GradientDrawable).apply {
            setColor(getColor(if (active) R.color.status_ok_container else R.color.status_warning_container))
            setStroke(
                resources.displayMetrics.density.toInt().coerceAtLeast(1),
                getColor(if (active) R.color.status_ok_stroke else R.color.status_warning_stroke)
            )
        }
        findViewById<ImageView>(R.id.iv_status_icon).apply {
            setImageResource(if (active) R.drawable.ic_status_shield else R.drawable.ic_status_warning)
            imageTintList = ColorStateList.valueOf(getColor(if (active) R.color.status_ok else R.color.status_warning))
        }
        findViewById<TextView>(R.id.tv_status_title).apply {
            setText(if (active) R.string.status_active_title else R.string.status_inactive_title)
            setTextColor(textColor)
        }
        findViewById<TextView>(R.id.tv_status_desc).apply {
            setText(if (active) R.string.status_active_desc else R.string.status_inactive_desc)
            setTextColor(textColor)
        }
        findViewById<View>(R.id.btn_grant_accessibility).visibility = if (active) View.GONE else View.VISIBLE

        updateTileButtonUI()
    }

    private fun updateTileButtonUI() {
        val isAdded = PreferencesManager.isTileAdded(this)
        if (isAdded) {
            btnAddQsTile.text = getString(R.string.btn_tile_added)
            btnAddQsTile.isEnabled = false
            btnAddQsTile.alpha = 0.6f
        } else {
            btnAddQsTile.text = getString(R.string.btn_add_tile)
            btnAddQsTile.isEnabled = true
            btnAddQsTile.alpha = 1.0f
        }
    }
}

