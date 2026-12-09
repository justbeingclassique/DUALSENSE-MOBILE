package com.nigel.dualsense

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Haptics through the phone's single vibration motor.
 * Phones do not have separate DualSense-style low/high frequency actuators,
 * so this only varies length and strength where the hardware allows it.
 *
 * Presets: 0 Standard, 1 Immersive, 2 Competitive, 3 Subtle, 4 Custom (Standard x customScale).
 */
class HapticEngine(context: Context) {

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    val hasAmplitudeControl: Boolean = vibrator?.hasAmplitudeControl() == true

    var enabled: Boolean = true
    var preset: Int = 0
    var customScale: Float = 0.75f

    /** Short tick for button presses. */
    fun click() {
        val ms = when (preset) { 1 -> 14L; 2 -> 6L; 3 -> 6L; else -> 10L }
        val amp = when (preset) { 1 -> 140; 2 -> 70; 3 -> 40; 4 -> (90 * customScale).toInt(); else -> 90 }
        pulse(ms, amp)
    }

    /** Distinct click when a trigger crosses its tension wall. */
    fun wallClick(strength: Float) {
        val ms = when (preset) { 1 -> 35L; 2 -> 14L; 3 -> 12L; else -> 22L }
        val amp = when (preset) { 1 -> 255; 2 -> 180; 3 -> 100; 4 -> (230 * customScale).toInt(); else -> 230 }
        pulse(ms, (amp * strength).toInt())
    }

    /** Progressive resistance tick while a trigger is pulled. level 0..1. */
    fun tick(level: Float) {
        val factor = when (preset) { 1 -> 1.3f; 2 -> 0f; 3 -> 0.5f; 4 -> customScale; else -> 1f }
        if (factor <= 0f) return
        pulse(6L, ((30 + 150 * level.coerceIn(0f, 1f)) * factor).toInt())
    }

    fun cancel() {
        vibrator?.cancel()
    }

    private fun pulse(ms: Long, amplitude: Int) {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        val amp = if (hasAmplitudeControl) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
        v.vibrate(VibrationEffect.createOneShot(ms, amp))
    }
}
