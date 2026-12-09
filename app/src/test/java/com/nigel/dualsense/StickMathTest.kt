package com.nigel.dualsense

import org.junit.Assert.assertEquals
import org.junit.Test

class StickMathTest {

    @Test
    fun insideDeadzoneIsZero() {
        assertEquals(0f, StickMath.shape(0.05f, 0.10f, StickCurve.LINEAR), 0.0001f)
    }

    @Test
    fun fullDeflectionIsOne() {
        assertEquals(1f, StickMath.shape(1f, 0.10f, StickCurve.LINEAR), 0.0001f)
    }

    @Test
    fun exponentialCurveIsSofterInTheMiddle() {
        // deadzone 0.15, raw 0.575 -> scaled 0.5 -> squared 0.25
        assertEquals(0.25f, StickMath.shape(0.575f, 0.15f, StickCurve.EXPONENTIAL, 2f), 0.001f)
    }

    @Test
    fun dpadCardinalAndDiagonal() {
        assertEquals(Btn.DPAD_RIGHT, StickMath.dpadDirection(10f, 0f, 1f))
        assertEquals(Btn.DPAD_RIGHT or Btn.DPAD_UP, StickMath.dpadDirection(10f, -10f, 1f))
        assertEquals(0, StickMath.dpadDirection(0.5f, 0f, 1f))
    }

    @Test
    fun triggerCurveKeepsEndsFixed() {
        assertEquals(0f, StickMath.triggerCurve(0f, 1.5f), 0.0001f)
        assertEquals(1f, StickMath.triggerCurve(1f, 1.5f), 0.0001f)
        assertEquals(0.25f, StickMath.triggerCurve(0.5f, 2f), 0.0001f)
    }
}
