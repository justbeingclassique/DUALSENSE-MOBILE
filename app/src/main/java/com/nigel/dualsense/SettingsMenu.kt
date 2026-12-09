package com.nigel.dualsense

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Opened by holding the PS button. Every choice is saved and applied at once. */
class SettingsMenu(
    private val activity: Activity,
    private val settings: Settings,
    private val hasGyro: Boolean,
    private val hasAccel: Boolean,
    private val apply: () -> Unit,
    private val calibrate: () -> Unit
) {

    fun show() {
        val items = arrayOf(
            "Haptics: " + Presets.hapticNames[settings.hapticPreset],
            "L2 trigger: " + Presets.triggers[settings.l2Preset].name,
            "R2 trigger: " + Presets.triggers[settings.r2Preset].name,
            "Motion: " + Presets.motionNames[settings.gyroMode],
            "Motion sensitivity: " + Presets.levelNames[settings.motionSens],
            "Calibrate and recenter motion",
            "Lightbar color",
            "Lightbar mode: " + Presets.lightModes[settings.lightMode],
            "Touchpad: " + if (settings.trackpadMode == 1) "PC trackpad" else "Gamepad",
            "Touchpad sensitivity: " + Presets.levelNames[settings.tpadSens]
        )
        AlertDialog.Builder(activity)
            .setTitle("Controller settings")
            .setItems(items) { _, i -> onItem(i) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun onItem(i: Int) {
        when (i) {
            0 -> choose("Haptics", Presets.hapticNames, settings.hapticPreset) { p ->
                settings.hapticPreset = p
                if (p == 4) {
                    choose("Custom haptic strength", Presets.customScaleNames, settings.hapticCustom) { v ->
                        settings.hapticCustom = v
                    }
                }
            }
            1 -> triggerChoice("L2 trigger", settings.l2Preset) { settings.l2Preset = it }
            2 -> triggerChoice("R2 trigger", settings.r2Preset) { settings.r2Preset = it }
            3 -> choose("Motion", Presets.motionNames, settings.gyroMode) { m ->
                if ((m == 1 || m == 2) && !hasGyro) {
                    Toast.makeText(activity, "This phone has no gyroscope", Toast.LENGTH_LONG).show()
                } else if (m == 3 && !hasAccel) {
                    Toast.makeText(activity, "This phone has no accelerometer", Toast.LENGTH_LONG).show()
                } else {
                    settings.gyroMode = m
                }
            }
            4 -> choose("Motion sensitivity", Presets.levelNames, settings.motionSens) { settings.motionSens = it }
            5 -> {
                calibrate()
                Toast.makeText(activity, "Hold the phone still for a moment", Toast.LENGTH_LONG).show()
                show()
            }
            6 -> colorMenu()
            7 -> choose("Lightbar mode", Presets.lightModes, settings.lightMode) { settings.lightMode = it }
            8 -> choose("Touchpad", arrayOf("Gamepad", "PC trackpad"), settings.trackpadMode) { settings.trackpadMode = it }
            9 -> choose("Touchpad sensitivity", Presets.levelNames, settings.tpadSens) { settings.tpadSens = it }
        }
    }

    private fun triggerChoice(title: String, current: Int, set: (Int) -> Unit) {
        val names = Array(Presets.triggers.size) { Presets.triggers[it].name }
        choose(title, names, current) { p ->
            set(p)
            if (p == names.size - 1) {
                choose("Custom tension wall", Presets.customWallNames, settings.customWall) { settings.customWall = it }
            }
        }
    }

    private fun choose(title: String, names: Array<String>, current: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setSingleChoiceItems(names, current) { d, which ->
                onPick(which)
                d.dismiss()
                apply()
                show()
            }
            .setNegativeButton("Back") { _, _ -> show() }
            .show()
    }

    private fun colorMenu() {
        val names = Presets.lightColorNames + arrayOf("Custom RGB...", "Brightness...")
        AlertDialog.Builder(activity)
            .setTitle("Lightbar color")
            .setItems(names) { _, i ->
                when {
                    i < Presets.lightColors.size -> {
                        settings.lightColor = Presets.lightColors[i]
                        apply()
                        show()
                    }
                    i == Presets.lightColors.size -> rgbDialog()
                    else -> {
                        var cur = 3
                        for (k in Presets.brightnessValues.indices) {
                            if (Presets.brightnessValues[k] == settings.lightBrightness) cur = k
                        }
                        choose("Brightness", Presets.brightnessNames, cur) {
                            settings.lightBrightness = Presets.brightnessValues[it]
                        }
                    }
                }
            }
            .setNegativeButton("Back") { _, _ -> show() }
            .show()
    }

    private fun rgbDialog() {
        val c = settings.lightColor
        val layout = LinearLayout(activity)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(48, 24, 48, 0)
        val start = intArrayOf(Color.red(c), Color.green(c), Color.blue(c))
        val labels = arrayOf("Red", "Green", "Blue")
        val bars = Array(3) { SeekBar(activity) }
        for (k in 0 until 3) {
            val t = TextView(activity)
            t.text = labels[k]
            bars[k].max = 255
            bars[k].progress = start[k]
            layout.addView(t)
            layout.addView(bars[k])
        }
        AlertDialog.Builder(activity)
            .setTitle("Custom color")
            .setView(layout)
            .setPositiveButton("Apply") { _, _ ->
                settings.lightColor = Color.rgb(bars[0].progress, bars[1].progress, bars[2].progress)
                apply()
                show()
            }
            .setNegativeButton("Cancel") { _, _ -> show() }
            .show()
    }
}
