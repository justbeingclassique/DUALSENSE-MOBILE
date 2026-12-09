package com.nigel.dualsense

import android.content.Context
import android.content.SharedPreferences

class TriggerProfile(
    val name: String,
    val wall: Float,          // finger travel (0..1) where the tension wall sits
    val gamma: Float,         // response curve of the analog output
    val tickStep: Float,      // progressive resistance tick spacing, 0 = none
    val breakStrength: Float  // strength of the click at the wall
)

object Presets {
    val triggers = arrayOf(
        TriggerProfile("Racing", 0.80f, 1.5f, 0f, 0.6f),
        TriggerProfile("Shooting", 0.45f, 1.0f, 0f, 1.0f),
        TriggerProfile("Heavy weapons", 0.65f, 1.3f, 0.10f, 1.0f),
        TriggerProfile("Bow and arrow", 0.90f, 1.0f, 0.08f, 0.8f),
        TriggerProfile("Custom", 0.50f, 1.0f, 0f, 0.8f)
    )
    val customWalls = floatArrayOf(0.30f, 0.50f, 0.70f, 0.90f)
    val customWallNames = arrayOf("Early (30%)", "Middle (50%)", "Late (70%)", "Very late (90%)")

    fun customProfile(wallIdx: Int) = TriggerProfile("Custom", customWalls[wallIdx], 1f, 0f, 0.8f)

    val hapticNames = arrayOf("Standard", "Immersive", "Competitive", "Subtle", "Custom")
    val customScales = floatArrayOf(0.25f, 0.5f, 0.75f, 1f)
    val customScaleNames = arrayOf("25%", "50%", "75%", "100%")

    val motionNames = arrayOf("Off", "Gyro aim (while L2 held)", "Gyro aim (always)", "Steering wheel")
    val levelNames = arrayOf("Low", "Medium", "High")

    val lightModes = arrayOf("Static", "Breathing", "Pulsing", "Flashing", "Health", "Telemetry")
    val lightColorNames = arrayOf("PS5 blue", "White", "Red", "Green", "Purple", "Orange", "Pink", "Cyan")
    val lightColors = intArrayOf(
        0xFF0070D1.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF2D2D.toInt(), 0xFF2DFF5A.toInt(),
        0xFF9B4DFF.toInt(), 0xFFFF8A00.toInt(), 0xFFFF4FA3.toInt(), 0xFF18E0FF.toInt()
    )
    val brightnessValues = intArrayOf(25, 50, 75, 100)
    val brightnessNames = arrayOf("25%", "50%", "75%", "100%")

    val tpadSens = floatArrayOf(0.7f, 1.0f, 1.5f)
}

/** Saved on the phone, so choices survive closing the app. */
class Settings(context: Context) {
    private val p: SharedPreferences =
        context.getSharedPreferences("dualsense_settings", Context.MODE_PRIVATE)

    private fun gi(k: String, d: Int) = p.getInt(k, d)
    private fun pi(k: String, v: Int) {
        p.edit().putInt(k, v).apply()
    }

    var hapticPreset: Int
        get() = gi("hapticPreset", 0)
        set(v) { pi("hapticPreset", v) }
    var hapticCustom: Int
        get() = gi("hapticCustom", 2)
        set(v) { pi("hapticCustom", v) }
    var l2Preset: Int
        get() = gi("l2Preset", 4)
        set(v) { pi("l2Preset", v) }
    var r2Preset: Int
        get() = gi("r2Preset", 4)
        set(v) { pi("r2Preset", v) }
    var customWall: Int
        get() = gi("customWall", 1)
        set(v) { pi("customWall", v) }
    var gyroMode: Int
        get() = gi("gyroMode", 0)
        set(v) { pi("gyroMode", v) }
    var motionSens: Int
        get() = gi("motionSens", 1)
        set(v) { pi("motionSens", v) }
    var lightColor: Int
        get() = gi("lightColor", 0xFF0070D1.toInt())
        set(v) { pi("lightColor", v) }
    var lightBrightness: Int
        get() = gi("lightBrightness", 100)
        set(v) { pi("lightBrightness", v) }
    var lightMode: Int
        get() = gi("lightMode", 0)
        set(v) { pi("lightMode", v) }
    var player: Int
        get() = gi("player", 1)
        set(v) { pi("player", v) }
    var tpadSens: Int
        get() = gi("tpadSens", 1)
        set(v) { pi("tpadSens", v) }
    var trackpadMode: Int
        get() = gi("trackpadMode", 0)
        set(v) { pi("trackpadMode", v) }
}
