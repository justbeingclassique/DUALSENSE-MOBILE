package com.nigel.dualsense

import kotlin.math.hypot
import kotlin.math.pow

/** Digital button bitmask. Same bit layout will be used by the network packet. */
object Btn {
    const val CROSS = 1 shl 0
    const val CIRCLE = 1 shl 1
    const val SQUARE = 1 shl 2
    const val TRIANGLE = 1 shl 3
    const val L1 = 1 shl 4
    const val R1 = 1 shl 5
    const val L2 = 1 shl 6
    const val R2 = 1 shl 7
    const val CREATE = 1 shl 8
    const val OPTIONS = 1 shl 9
    const val L3 = 1 shl 10
    const val R3 = 1 shl 11
    const val PS = 1 shl 12
    const val MUTE = 1 shl 13
    const val DPAD_UP = 1 shl 14
    const val DPAD_DOWN = 1 shl 15
    const val DPAD_LEFT = 1 shl 16
    const val DPAD_RIGHT = 1 shl 17
    const val TPAD_LEFT = 1 shl 18
    const val TPAD_RIGHT = 1 shl 19
}

object Swipe {
    const val NONE = 0
    const val LEFT = 1
    const val RIGHT = 2
    const val UP = 3
    const val DOWN = 4
}

/**
 * Live controller state. One instance is reused to avoid allocations.
 * Stick axes are normalized -1.0..+1.0, with +Y = up. Triggers are 0.0..1.0.
 */
class ControllerState {
    var buttons: Int = 0
    var lx: Float = 0f
    var ly: Float = 0f
    var rx: Float = 0f
    var ry: Float = 0f
    var l2: Float = 0f
    var r2: Float = 0f

    // touchpad (finger positions normalized 0..1 inside the pad)
    var t1Active = false
    var t1x = 0f
    var t1y = 0f
    var t2Active = false
    var t2x = 0f
    var t2y = 0f
    var tpadDx = 0f      // cursor movement since last report, in pixels
    var tpadDy = 0f
    var scrollDy = 0f    // two-finger scroll since last report
    var pinch = 0f       // two-finger distance change since last report
    var swipe = Swipe.NONE

    // motion (raw sensor values in device axes; filled only while a motion mode is on)
    var gyroX = 0f
    var gyroY = 0f
    var gyroZ = 0f
    var accelX = 0f
    var accelY = 0f
    var accelZ = 0f

    var player = 1
    var lightColor = 0xFF0070D1.toInt()
}

enum class StickCurve { LINEAR, EXPONENTIAL }

object StickMath {

    /** Trigger response curve. gamma 1 = linear, above 1 = softer start. */
    fun triggerCurve(raw: Float, gamma: Float): Float = raw.coerceIn(0f, 1f).pow(gamma)

    /** Takes raw displacement 0..1 and returns shaped magnitude 0..1 after deadzone and curve. */
    fun shape(raw: Float, deadzone: Float, curve: StickCurve, exponent: Float = 2f): Float {
        val m = raw.coerceIn(0f, 1f)
        if (m <= deadzone) return 0f
        val scaled = ((m - deadzone) / (1f - deadzone)).coerceIn(0f, 1f)
        return when (curve) {
            StickCurve.LINEAR -> scaled
            StickCurve.EXPONENTIAL -> scaled.pow(exponent)
        }
    }

    /**
     * Eight-direction D-pad. dx/dy are screen offsets from the D-pad centre (y grows downward).
     * Returns a mask of Btn.DPAD_* bits. Cardinals cover 60 degrees, diagonals 30 degrees.
     */
    fun dpadDirection(dx: Float, dy: Float, deadRadius: Float): Int {
        val dist = hypot(dx, dy)
        if (dist < deadRadius || dist == 0f) return 0
        val nx = dx / dist
        val ny = dy / dist
        var m = 0
        if (nx > 0.5f) m = m or Btn.DPAD_RIGHT
        if (nx < -0.5f) m = m or Btn.DPAD_LEFT
        if (ny < -0.5f) m = m or Btn.DPAD_UP
        if (ny > 0.5f) m = m or Btn.DPAD_DOWN
        return m
    }
}
