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

    /** Short tick for button presses. */
    fun click() = pulse(10L, 90)

    /** Stronger tick used when a trigger crosses its tension wall. */
    fun strongClick() = pulse(22L, 230)

    fun cancel() {
        vibrator?.cancel()
    }

    private fun pulse(ms: Long, amplitude: Int) {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        val amp = if (hasAmplitudeControl) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
        v.vibrate(VibrationEffect.createOneShot(ms, amp))
    }
}
