package com.nigel.dualsense

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val MAX_POINTERS = 16

private const val Z_NONE = 0
private const val Z_L_STICK = 1
private const val Z_R_STICK = 2
private const val Z_DPAD = 3
private const val Z_FACE = 4
private const val Z_L2 = 5
private const val Z_R2 = 6
private const val Z_L1 = 7
private const val Z_R1 = 8
private const val Z_CREATE = 9
private const val Z_OPTIONS = 10
private const val Z_PS = 11
private const val Z_MUTE = 12
private const val Z_TPAD = 13
private const val Z_LIGHT = 14
private const val Z_PLAYER = 15

// Original PlayStation 5 look: white shell, black centre panel, PlayStation blue.
private val C_BG = 0xFF050607.toInt()
private val C_SHELL_TOP = 0xFFF4F6FA.toInt()
private val C_SHELL_BOT = 0xFFD7DCE6.toInt()
private val C_PANEL = 0xFF15171C.toInt()
private val C_WHITE = 0xFFFFFFFF.toInt()
private val C_BTN_DOWN = 0xFFCFE2FA.toInt()
private val C_DARK_BTN = 0xFF2A2D35.toInt()
private val C_EDGE_DARK = 0x33000000
private val C_EDGE_LIGHT = 0x33FFFFFF
private val C_SHADOW = 0x22000000
private val C_TEXT_DARK = 0xFF3A3F4B.toInt()
private val C_TEXT_LIGHT = 0xFFC9CFDB.toInt()
private val C_TRACK = 0xFFC8CEDA.toInt()
private val C_ACCENT = 0xFF0070D1.toInt()
private val C_TRI = 0xFF3CB371.toInt()
private val C_CIRCLE = 0xFFE8433F.toInt()
private val C_CROSS = 0xFF3E7DEB.toInt()
private val C_SQUARE = 0xFFD66FB3.toInt()
private val C_MUTE_ON = 0xFFFF8A00.toInt()

class ControllerView(context: Context) : View(context) {

    fun interface Listener {
        fun onState(state: ControllerState)
    }

    var listener: Listener? = null
    var haptics: HapticEngine? = null
    var onMenuRequested: (() -> Unit)? = null
    var onLightModeTap: ((Int) -> Unit)? = null
    var onPlayerTap: ((Int) -> Unit)? = null

    // stick tuning
    var deadzone = 0.10f
    var curve = StickCurve.EXPONENTIAL
    var curveExponent = 1.5f
    var doubleTapMs = 300L

    // trigger profiles
    var lProfile: TriggerProfile = Presets.customProfile(1)
    var rProfile: TriggerProfile = Presets.customProfile(1)

    // touchpad
    var tpadSens = 1.0f
    var trackpadMode = false

    // lightbar (health and telemetry are fed by the PC companion in a later phase)
    var lightColor = 0xFF0070D1.toInt()
    var lightBrightness = 1f
    var lightMode = 0
    var health = 1f
    var telemetryColor = 0xFF0070D1.toInt()
    var player = 1

    // motion
    private var gyroMode = 0
    private var motionSens = 1

    val state = ControllerState()

    // ---- pointer tracking ----
    private val active = BooleanArray(MAX_POINTERS)
    private val zone = IntArray(MAX_POINTERS)
    private val px = FloatArray(MAX_POINTERS)
    private val py = FloatArray(MAX_POINTERS)
    private val clickHeld = BooleanArray(MAX_POINTERS)
    private val dragHeld = BooleanArray(MAX_POINTERS)
    private val tpStartX = FloatArray(MAX_POINTERS)
    private val tpStartY = FloatArray(MAX_POINTERS)
    private val tpStartT = LongArray(MAX_POINTERS)
    private val lastStickDown = longArrayOf(-10000L, -10000L)
    private var muted = false

    // touchpad gesture accumulators
    private var tpadMulti = false
    private var lastTapTime = -10000L
    private var clickMask = 0
    private var clickUntil = 0L
    private var pendingSwipe = Swipe.NONE
    private var accDx = 0f
    private var accDy = 0f
    private var accScroll = 0f
    private var accPinch = 0f

    private val reapply = Runnable { recompute() }
    private val menuRunnable = Runnable {
        var held = false
        for (i in 0 until MAX_POINTERS) if (active[i] && zone[i] == Z_PS) held = true
        if (held) {
            haptics?.click()
            releaseAll()
            onMenuRequested?.invoke()
        }
    }

    // stick values from touch and from motion are kept apart, then added
    private var tLx = 0f
    private var tLy = 0f
    private var tRx = 0f
    private var tRy = 0f
    private var mLx = 0f
    private var mRx = 0f
    private var mRy = 0f
    private var rawL2 = 0f
    private var rawR2 = 0f
    private var prevRawL2 = 0f
    private var prevRawR2 = 0f

    // motion processing
    private var aimSmX = 0f
    private var aimSmY = 0f
    private var steerSm = 0f
    private var steerOffset = 0f
    private var lastAngle = 0f
    private var biasX = 0f
    private var biasY = 0f
    private var calibCount = 0
    private var calibSumX = 0f
    private var calibSumY = 0f

    // ---- geometry ----
    private var w = 0f
    private var h = 0f
    private var dpadCx = 0f
    private var dpadCy = 0f
    private var dpadR = 0f
    private var dpadArm = 0f
    private var faceCx = 0f
    private var faceCy = 0f
    private var faceOff = 0f
    private var faceR = 0f
    private var lsCx = 0f
    private var lsCy = 0f
    private var rsCx = 0f
    private var rsCy = 0f
    private var stickBase = 0f
    private var stickMax = 0f
    private var knobR = 0f
    private var psX = 0f
    private var psY = 0f
    private var psR = 0f
    private var muteX = 0f
    private var muteY = 0f
    private var muteR = 0f
    private var ledY = 0f
    private var ledGap = 0f
    private var ledR = 0f
    private val l2Rect = RectF()
    private val r2Rect = RectF()
    private val l1Rect = RectF()
    private val r1Rect = RectF()
    private val createRect = RectF()
    private val optionsRect = RectF()
    private val tpadRect = RectF()
    private val lightL = RectF()
    private val lightR = RectF()
    private val lightHitL = RectF()
    private val lightHitR = RectF()
    private val playerHit = RectF()

    // knob animation
    private var lTx = 0f
    private var lTy = 0f
    private var rTx = 0f
    private var rTy = 0f
    private var lKx = 0f
    private var lKy = 0f
    private var rKx = 0f
    private var rKy = 0f

    // drawing helpers
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val tmp = RectF()
    private val path = Path()
    private var shellShader: Shader? = null
    private var knobShader: Shader? = null
    private val dpadMasks = intArrayOf(Btn.DPAD_UP, Btn.DPAD_RIGHT, Btn.DPAD_DOWN, Btn.DPAD_LEFT)

    override fun onSizeChanged(newW: Int, newH: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(newW, newH, oldW, oldH)
        w = newW.toFloat()
        h = newH.toFloat()

        // Layout rule: every control has its own space, nothing overlaps.
        dpadCx = 0.185f * w
        dpadCy = 0.47f * h
        dpadR = 0.19f * h
        dpadArm = 0.06f * h

        faceCx = 0.815f * w
        faceCy = dpadCy
        faceOff = 0.14f * h
        faceR = 0.07f * h

        lsCx = 0.36f * w
        lsCy = 0.78f * h
        rsCx = 0.64f * w
        rsCy = lsCy
        stickBase = 0.13f * h
        stickMax = 0.07f * h
        knobR = 0.06f * h

        psX = 0.5f * w
        psY = 0.66f * h
        psR = 0.045f * h
        muteX = 0.5f * w
        muteY = 0.84f * h
        muteR = 0.035f * h

        ledY = 0.56f * h
        ledGap = 0.03f * w
        ledR = 0.012f * h

        l2Rect.set(0.03f * w, 0.06f * h, 0.095f * w, 0.36f * h)
        r2Rect.set(0.905f * w, 0.06f * h, 0.97f * w, 0.36f * h)
        l1Rect.set(0.115f * w, 0.06f * h, 0.255f * w, 0.17f * h)
        r1Rect.set(0.745f * w, 0.06f * h, 0.885f * w, 0.17f * h)

        createRect.set(0.36f * w, 0.08f * h, 0.45f * w, 0.155f * h)
        optionsRect.set(0.55f * w, 0.08f * h, 0.64f * w, 0.155f * h)

        tpadRect.set(0.34f * w, 0.20f * h, 0.66f * w, 0.50f * h)
        lightL.set(0.322f * w, 0.20f * h, 0.334f * w, 0.50f * h)
        lightR.set(0.666f * w, 0.20f * h, 0.678f * w, 0.50f * h)
        lightHitL.set(0.310f * w, 0.20f * h, 0.338f * w, 0.50f * h)
        lightHitR.set(0.662f * w, 0.20f * h, 0.690f * w, 0.50f * h)
        playerHit.set(0.43f * w, 0.535f * h, 0.57f * w, 0.585f * h)

        shellShader = LinearGradient(0f, 0.025f * h, 0f, 0.975f * h, C_SHELL_TOP, C_SHELL_BOT, Shader.TileMode.CLAMP)
        knobShader = RadialGradient(
            -knobR * 0.3f, -knobR * 0.3f, knobR * 1.4f,
            intArrayOf(0xFF4A5060.toInt(), 0xFF101216.toInt()), null, Shader.TileMode.CLAMP
        )

        if (Build.VERSION.SDK_INT >= 29) {
            setSystemGestureExclusionRects(listOf(Rect(0, 0, newW, newH)))
        }
    }

    // =====================================================================
    // Settings
    // =====================================================================

    fun applySettings(s: Settings) {
        haptics?.let {
            it.preset = s.hapticPreset
            it.customScale = Presets.customScales[s.hapticCustom]
        }
        lProfile = profileFor(s.l2Preset, s.customWall)
        rProfile = profileFor(s.r2Preset, s.customWall)
        setMotion(s.gyroMode, s.motionSens)
        tpadSens = Presets.tpadSens[s.tpadSens]
        trackpadMode = s.trackpadMode == 1
        lightColor = s.lightColor
        lightBrightness = s.lightBrightness / 100f
        lightMode = s.lightMode
        player = s.player
        state.player = player
        invalidate()
    }

    private fun profileFor(i: Int, wallIdx: Int): TriggerProfile =
        if (i >= Presets.triggers.size - 1) Presets.customProfile(wallIdx) else Presets.triggers[i]

    private fun setMotion(mode: Int, sens: Int) {
        gyroMode = mode
        motionSens = sens
        mLx = 0f
        mRx = 0f
        mRy = 0f
        aimSmX = 0f
        aimSmY = 0f
        steerSm = 0f
        publishSticks()
    }

    /** Starts a short calibration: hold the phone still. Also recenters steering. */
    fun calibrateMotion() {
        calibCount = 100
        calibSumX = 0f
        calibSumY = 0f
        steerOffset = lastAngle
        steerSm = 0f
    }

    // =====================================================================
    // Motion (gyro aiming and steering wheel)
    // =====================================================================

    fun handleMotion(gx: Float, gy: Float, gz: Float, ax: Float, ay: Float, az: Float) {
        val s = state
        s.gyroX = gx
        s.gyroY = gy
        s.gyroZ = gz
        s.accelX = ax
        s.accelY = ay
        s.accelZ = az

        // Device axes to screen axes (x right, y up) for either landscape direction.
        val rot = display?.rotation ?: Surface.ROTATION_90
        val sgn = if (rot == Surface.ROTATION_270) -1f else 1f
        val gsx = -sgn * gy
        val gsy = sgn * gx
        val asx = -sgn * ay
        val asy = sgn * ax

        when (gyroMode) {
            1, 2 -> {
                val rawX = -gsy // turn right = stick right
                val rawY = gsx  // tilt up = stick up
                if (calibCount > 0) {
                    calibSumX += rawX
                    calibSumY += rawY
                    calibCount--
                    if (calibCount == 0) {
                        biasX = calibSumX / 100f
                        biasY = calibSumY / 100f
                    }
                    mRx = 0f
                    mRy = 0f
                } else {
                    val mul = when (motionSens) { 0 -> 0.6f; 2 -> 1.6f; else -> 1.0f }
                    var tx = rawX - biasX
                    var ty = rawY - biasY
                    if (abs(tx) < 0.03f) tx = 0f
                    if (abs(ty) < 0.03f) ty = 0f
                    aimSmX += (tx / 3f * mul - aimSmX) * 0.5f
                    aimSmY += (ty / 3f * mul - aimSmY) * 0.5f
                    val on = gyroMode == 2 || s.l2 > 0.1f
                    mRx = if (on) aimSmX.coerceIn(-1f, 1f) else 0f
                    mRy = if (on) aimSmY.coerceIn(-1f, 1f) else 0f
                }
            }
            3 -> {
                val angle = atan2(-asx, asy) * 57.29578f // roll in degrees, right = positive
                lastAngle = angle
                val lock = when (motionSens) { 0 -> 90f; 2 -> 40f; else -> 60f }
                val v = ((angle - steerOffset) / lock).coerceIn(-1f, 1f)
                val shaped = if (v < 0f) -StickMath.shape(-v, 0.05f, StickCurve.LINEAR)
                else StickMath.shape(v, 0.05f, StickCurve.LINEAR)
                steerSm += (shaped - steerSm) * 0.35f
                mLx = steerSm
            }
        }
        publishSticks()
        listener?.onState(s)
    }

    private fun publishSticks() {
        val s = state
        s.lx = (tLx + mLx).coerceIn(-1f, 1f)
        s.ly = tLy
        s.rx = (tRx + mRx).coerceIn(-1f, 1f)
        s.ry = (tRy + mRy).coerceIn(-1f, 1f)
    }

    // =====================================================================
    // Touch handling
    // =====================================================================

    private fun tpadCount(): Int {
        var n = 0
        for (i in 0 until MAX_POINTERS) if (active[i] && zone[i] == Z_TPAD) n++
        return n
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val id = e.getPointerId(idx)
                if (id < MAX_POINTERS) startPointer(id, e.getX(idx), e.getY(idx), e.eventTime)
            }
            MotionEvent.ACTION_MOVE -> moveTouches(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                if (id < MAX_POINTERS) endPointer(id, e.eventTime)
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        recompute()
        return true
    }

    private fun moveTouches(e: MotionEvent) {
        val n = tpadCount()
        var a = -1
        var b2 = -1
        var oldDist = 0f
        if (n >= 2) {
            for (i in 0 until MAX_POINTERS) {
                if (active[i] && zone[i] == Z_TPAD) {
                    if (a < 0) a = i else if (b2 < 0) b2 = i
                }
            }
            oldDist = hypot(px[a] - px[b2], py[a] - py[b2])
        }
        for (i in 0 until e.pointerCount) {
            val id = e.getPointerId(i)
            if (id < MAX_POINTERS && active[id]) {
                val nx = e.getX(i)
                val ny = e.getY(i)
                if (zone[id] == Z_TPAD) {
                    val dx = nx - px[id]
                    val dy = ny - py[id]
                    if (n == 1) {
                        accDx += dx * tpadSens
                        accDy += dy * tpadSens
                    } else if (n >= 2) {
                        accScroll += dy * 0.5f * tpadSens
                    }
                }
                px[id] = nx
                py[id] = ny
            }
        }
        if (n >= 2) accPinch += hypot(px[a] - px[b2], py[a] - py[b2]) - oldDist
    }

    private fun cancelAll() {
        for (i in 0 until MAX_POINTERS) active[i] = false
        tpadMulti = false
        removeCallbacks(menuRunnable)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) releaseAll()
    }

    /** Lifts every finger. Used on pause so nothing is left held down. */
    fun releaseAll() {
        cancelAll()
        recompute()
    }

    private fun startPointer(id: Int, x: Float, y: Float, time: Long) {
        val z = hitTest(x, y)
        if (z == Z_NONE) {
            active[id] = false
            return
        }
        active[id] = true
        zone[id] = z
        px[id] = x
        py[id] = y
        clickHeld[id] = false
        dragHeld[id] = false

        when (z) {
            Z_L_STICK, Z_R_STICK -> {
                val s = if (z == Z_L_STICK) 0 else 1
                if (time - lastStickDown[s] <= doubleTapMs) {
                    clickHeld[id] = true // double-tap and hold = L3 / R3
                    lastStickDown[s] = -10000L
                } else {
                    lastStickDown[s] = time
                }
            }
            Z_MUTE -> muted = !muted
            Z_PS -> postDelayed(menuRunnable, 600L)
            Z_TPAD -> {
                tpStartX[id] = x
                tpStartY[id] = y
                tpStartT[id] = time
                if (tpadCount() >= 2) tpadMulti = true
                if (trackpadMode && !tpadMulti && time - lastTapTime <= doubleTapMs) {
                    dragHeld[id] = true // double-tap and hold = click-and-drag
                    lastTapTime = -10000L
                }
            }
            Z_LIGHT -> {
                lightMode = (lightMode + 1) % Presets.lightModes.size
                onLightModeTap?.invoke(lightMode)
                haptics?.click()
            }
            Z_PLAYER -> {
                player = if (player >= 4) 1 else player + 1
                state.player = player
                onPlayerTap?.invoke(player)
                haptics?.click()
            }
        }
    }

    private fun endPointer(id: Int, time: Long) {
        if (!active[id]) return
        if (zone[id] == Z_PS) removeCallbacks(menuRunnable)
        if (zone[id] == Z_TPAD && !tpadMulti && !dragHeld[id]) {
            val dur = time - tpStartT[id]
            val nx = (px[id] - tpStartX[id]) / tpadRect.width()
            val ny = (py[id] - tpStartY[id]) / tpadRect.height()
            val travel = max(abs(nx), abs(ny))
            if (dur < 220L && travel < 0.06f) {
                clickMask = if (tpStartX[id] < tpadRect.centerX()) Btn.TPAD_LEFT else Btn.TPAD_RIGHT
                clickUntil = SystemClock.uptimeMillis() + 90L
                lastTapTime = time
                haptics?.click()
                postDelayed(reapply, 100L)
            } else if (dur < 700L && travel > 0.35f) {
                pendingSwipe = if (abs(nx) > abs(ny)) {
                    if (nx < 0f) Swipe.LEFT else Swipe.RIGHT
                } else {
                    if (ny < 0f) Swipe.UP else Swipe.DOWN
                }
            }
        }
        active[id] = false
        if (tpadCount() == 0) tpadMulti = false
    }

    private fun hitTest(x: Float, y: Float): Int {
        var best = Z_NONE
        var bestScore = 1f
        fun consider(z: Int, cx: Float, cy: Float, r: Float) {
            val s = hypot(x - cx, y - cy) / r
            if (s <= bestScore) {
                bestScore = s
                best = z
            }
        }
        consider(Z_DPAD, dpadCx, dpadCy, dpadR * 1.05f)
        consider(Z_FACE, faceCx, faceCy, faceOff + faceR * 1.25f)
        consider(Z_L_STICK, lsCx, lsCy, stickBase * 1.35f)
        consider(Z_R_STICK, rsCx, rsCy, stickBase * 1.35f)
        consider(Z_PS, psX, psY, psR * 1.2f)
        consider(Z_MUTE, muteX, muteY, muteR * 1.4f)
        if (best != Z_NONE) return best

        if (lightHitL.contains(x, y) || lightHitR.contains(x, y)) return Z_LIGHT
        if (tpadRect.contains(x, y)) return Z_TPAD
        if (playerHit.contains(x, y)) return Z_PLAYER
        if (l2Rect.contains(x, y)) return Z_L2
        if (r2Rect.contains(x, y)) return Z_R2
        if (l1Rect.contains(x, y)) return Z_L1
        if (r1Rect.contains(x, y)) return Z_R1
        if (createRect.contains(x, y)) return Z_CREATE
        if (optionsRect.contains(x, y)) return Z_OPTIONS
        return Z_NONE
    }

    private fun faceMask(x: Float, y: Float): Int {
        val r = faceR * 1.25f
        var m = 0
        if (hypot(x - faceCx, y - (faceCy - faceOff)) <= r) m = m or Btn.TRIANGLE
        if (hypot(x - faceCx, y - (faceCy + faceOff)) <= r) m = m or Btn.CROSS
        if (hypot(x - (faceCx - faceOff), y - faceCy) <= r) m = m or Btn.SQUARE
        if (hypot(x - (faceCx + faceOff), y - faceCy) <= r) m = m or Btn.CIRCLE
        return m
    }

    /** Haptics for one trigger. Returns true if it produced a haptic. */
    private fun triggerHaptics(prev: Float, now: Float, p: TriggerProfile): Boolean {
        val hp = haptics ?: return false
        if (prev < p.wall && now >= p.wall) {
            hp.wallClick(p.breakStrength)
            return true
        }
        if (prev >= p.wall && now < p.wall) {
            hp.click()
            return true
        }
        if (p.tickStep > 0f && now < p.wall && abs(now - prev) > 0f) {
            if ((prev / p.tickStep).toInt() != (now / p.tickStep).toInt()) {
                hp.tick(now / p.wall)
                return true
            }
        }
        return false
    }

    /** Rebuilds the whole controller state from the fingers currently down. */
    private fun recompute() {
        var b = if (muted) Btn.MUTE else 0
        var lx = 0f
        var ly = 0f
        var rx = 0f
        var ry = 0f
        var rl2 = 0f
        var rr2 = 0f
        var seen = 0
        var t1a = false
        var t1x = 0f
        var t1y = 0f
        var t2a = false
        var t2x = 0f
        var t2y = 0f
        lTx = 0f
        lTy = 0f
        rTx = 0f
        rTy = 0f

        for (i in 0 until MAX_POINTERS) {
            if (!active[i]) continue
            val x = px[i]
            val y = py[i]
            when (zone[i]) {
                Z_L1 -> b = b or Btn.L1
                Z_R1 -> b = b or Btn.R1
                Z_L2 -> rl2 = max(rl2, ((y - l2Rect.top) / l2Rect.height()).coerceIn(0f, 1f))
                Z_R2 -> rr2 = max(rr2, ((y - r2Rect.top) / r2Rect.height()).coerceIn(0f, 1f))
                Z_CREATE -> b = b or Btn.CREATE
                Z_OPTIONS -> b = b or Btn.OPTIONS
                Z_PS -> b = b or Btn.PS
                Z_DPAD -> b = b or StickMath.dpadDirection(x - dpadCx, y - dpadCy, dpadR * 0.18f)
                Z_FACE -> b = b or faceMask(x, y)
                Z_TPAD -> {
                    val nx = ((x - tpadRect.left) / tpadRect.width()).coerceIn(0f, 1f)
                    val ny = ((y - tpadRect.top) / tpadRect.height()).coerceIn(0f, 1f)
                    if (seen == 0) {
                        t1a = true
                        t1x = nx
                        t1y = ny
                    } else if (seen == 1) {
                        t2a = true
                        t2x = nx
                        t2y = ny
                    }
                    seen++
                    if (dragHeld[i]) b = b or Btn.TPAD_LEFT
                }
                Z_L_STICK -> {
                    val dx = x - lsCx
                    val dy = y - lsCy
                    val r = hypot(dx, dy)
                    if (r > 0f) {
                        val mag = StickMath.shape(r / stickMax, deadzone, curve, curveExponent)
                        lx = dx / r * mag
                        ly = -dy / r * mag
                        val shown = min(r, stickMax)
                        lTx = dx / r * shown
                        lTy = dy / r * shown
                    }
                    if (clickHeld[i]) b = b or Btn.L3
                }
                Z_R_STICK -> {
                    val dx = x - rsCx
                    val dy = y - rsCy
                    val r = hypot(dx, dy)
                    if (r > 0f) {
                        val mag = StickMath.shape(r / stickMax, deadzone, curve, curveExponent)
                        rx = dx / r * mag
                        ry = -dy / r * mag
                        val shown = min(r, stickMax)
                        rTx = dx / r * shown
                        rTy = dy / r * shown
                    }
                    if (clickHeld[i]) b = b or Btn.R3
                }
            }
        }

        if (SystemClock.uptimeMillis() < clickUntil) b = b or clickMask

        rawL2 = rl2
        rawR2 = rr2
        val l2 = StickMath.triggerCurve(rl2, lProfile.gamma)
        val r2 = StickMath.triggerCurve(rr2, rProfile.gamma)
        if (l2 >= 0.9f) b = b or Btn.L2
        if (r2 >= 0.9f) b = b or Btn.R2

        val s = state
        var buzzed = triggerHaptics(prevRawL2, rl2, lProfile)
        buzzed = triggerHaptics(prevRawR2, rr2, rProfile) or buzzed
        prevRawL2 = rl2
        prevRawR2 = rr2
        val newly = b and s.buttons.inv() and (Btn.L2 or Btn.R2).inv()
        if (!buzzed && newly != 0) haptics?.click()

        s.buttons = b
        tLx = lx
        tLy = ly
        tRx = rx
        tRy = ry
        s.l2 = l2
        s.r2 = r2
        publishSticks()
        s.t1Active = t1a
        s.t1x = t1x
        s.t1y = t1y
        s.t2Active = t2a
        s.t2x = t2x
        s.t2y = t2y
        s.tpadDx = accDx
        s.tpadDy = accDy
        s.scrollDy = accScroll
        s.pinch = accPinch
        s.swipe = pendingSwipe

        listener?.onState(s)

        accDx = 0f
        accDy = 0f
        accScroll = 0f
        accPinch = 0f
        pendingSwipe = Swipe.NONE
        invalidate()
    }

    // =====================================================================
    // Drawing
    // =====================================================================

    private fun has(b: Int, m: Int) = (b and m) != 0

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    private fun ease(cur: Float, target: Float): Float {
        val n = cur + (target - cur) * 0.35f
        return if (abs(target - n) < 0.3f) target else n
    }

    private fun lightColorNow(): Int {
        val t = (SystemClock.uptimeMillis() % 100000L) / 1000f
        var base = lightColor
        var f = 1f
        when (lightMode) {
            1 -> f = 0.2f + 0.8f * (0.5f + 0.5f * sin(2.0 * PI * t / 3.0).toFloat())
            2 -> {
                val v = abs(sin(2.0 * PI * t / 0.9)).toFloat()
                f = 0.15f + 0.85f * v * v * v
            }
            3 -> f = if (((t * 2f).toInt() and 1) == 0) 1f else 0.05f
            4 -> base = when {
                health < 0.34f -> 0xFFFF2D2D.toInt()
                health < 0.67f -> 0xFFFFC21A.toInt()
                else -> 0xFF2DFF5A.toInt()
            }
            5 -> base = telemetryColor
        }
        f *= lightBrightness
        return Color.rgb(
            (Color.red(base) * f).toInt(),
            (Color.green(base) * f).toInt(),
            (Color.blue(base) * f).toInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (w <= 0f) return
        val b = state.buttons

        fill.color = C_BG
        canvas.drawRect(0f, 0f, w, h, fill)

        // shell and centre panel
        tmp.set(0.012f * w, 0.025f * h, 0.988f * w, 0.975f * h)
        fill.shader = shellShader
        canvas.drawRoundRect(tmp, 0.14f * h, 0.14f * h, fill)
        fill.shader = null
        tmp.set(0.305f * w, 0.04f * h, 0.695f * w, 0.96f * h)
        fill.color = C_PANEL
        canvas.drawRoundRect(tmp, 0.10f * h, 0.10f * h, fill)

        drawTrigger(canvas, l2Rect, rawL2, lProfile.wall, "L2")
        drawTrigger(canvas, r2Rect, rawR2, rProfile.wall, "R2")
        drawPill(canvas, l1Rect, "L1", has(b, Btn.L1), false)
        drawPill(canvas, r1Rect, "R1", has(b, Btn.R1), false)

        drawDpad(canvas, b)
        drawFace(canvas, b)

        drawTouchpad(canvas)
        val col = lightColorNow()
        state.lightColor = col
        drawStrip(canvas, lightL, col)
        drawStrip(canvas, lightR, col)
        drawPlayerLeds(canvas)

        drawPill(canvas, createRect, "CREATE", has(b, Btn.CREATE), true)
        drawPill(canvas, optionsRect, "OPTIONS", has(b, Btn.OPTIONS), true)
        drawPs(canvas, has(b, Btn.PS))
        label(canvas, "HOLD PS FOR MENU", psX, 0.735f * h, 0.02f * h, 0x66FFFFFF)
        drawMute(canvas)

        lKx = ease(lKx, lTx)
        lKy = ease(lKy, lTy)
        rKx = ease(rKx, rTx)
        rKy = ease(rKy, rTy)
        drawStick(canvas, lsCx, lsCy, lKx, lKy, has(b, Btn.L3))
        drawStick(canvas, rsCx, rsCy, rKx, rKy, has(b, Btn.R3))

        if (lightMode in 1..3 || lKx != lTx || lKy != lTy || rKx != rTx || rKy != rTy) {
            postInvalidateOnAnimation()
        }
    }

    private fun label(c: Canvas, text: String, cx: Float, cy: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        c.drawText(text, cx, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
    }

    private fun drawTrigger(c: Canvas, r: RectF, value: Float, wall: Float, name: String) {
        val rad = 0.02f * h
        fill.color = C_TRACK
        c.drawRoundRect(r, rad, rad, fill)
        if (value > 0f) {
            tmp.set(r.left, r.top, r.right, r.top + r.height() * value)
            fill.color = C_ACCENT
            c.drawRoundRect(tmp, rad, rad, fill)
        }
        val wallY = r.top + r.height() * wall
        stroke.color = 0xCC000000.toInt()
        stroke.strokeWidth = 0.005f * h
        c.drawLine(r.left + 0.012f * h, wallY, r.right - 0.012f * h, wallY, stroke)
        stroke.color = C_EDGE_DARK
        stroke.strokeWidth = 0.004f * h
        c.drawRoundRect(r, rad, rad, stroke)
        label(c, name, r.centerX(), r.bottom + 0.045f * h, 0.036f * h, C_TEXT_DARK)
    }

    private fun drawPill(c: Canvas, r: RectF, name: String, pressed: Boolean, dark: Boolean) {
        val rad = r.height() / 2f
        if (!dark) {
            tmp.set(r.left, r.top + 0.006f * h, r.right, r.bottom + 0.006f * h)
            fill.color = C_SHADOW
            c.drawRoundRect(tmp, rad, rad, fill)
        }
        fill.color = if (pressed) C_ACCENT else if (dark) C_DARK_BTN else C_WHITE
        c.drawRoundRect(r, rad, rad, fill)
        stroke.color = if (dark) C_EDGE_LIGHT else C_EDGE_DARK
        stroke.strokeWidth = 0.004f * h
        c.drawRoundRect(r, rad, rad, stroke)
        val tc = if (pressed) C_WHITE else if (dark) C_TEXT_LIGHT else C_TEXT_DARK
        label(c, name, r.centerX(), r.centerY(), if (dark) 0.026f * h else 0.036f * h, tc)
    }

    private fun drawPs(c: Canvas, pressed: Boolean) {
        fill.color = if (pressed) C_ACCENT else C_DARK_BTN
        c.drawCircle(psX, psY, psR, fill)
        stroke.color = C_EDGE_LIGHT
        stroke.strokeWidth = 0.004f * h
        c.drawCircle(psX, psY, psR, stroke)
        label(c, "PS", psX, psY, 0.04f * h, C_WHITE)
    }

    private fun drawMute(c: Canvas) {
        val on = muted
        if (on) {
            fill.color = withAlpha(C_MUTE_ON, 60)
            c.drawCircle(muteX, muteY, muteR * 1.9f, fill)
            fill.color = withAlpha(C_MUTE_ON, 90)
            c.drawCircle(muteX, muteY, muteR * 1.45f, fill)
        }
        fill.color = C_DARK_BTN
        c.drawCircle(muteX, muteY, muteR, fill)
        stroke.color = if (on) C_MUTE_ON else C_EDGE_LIGHT
        stroke.strokeWidth = 0.005f * h
        c.drawCircle(muteX, muteY, muteR, stroke)

        val ic = if (on) C_MUTE_ON else C_TEXT_LIGHT
        val u = h
        stroke.color = ic
        stroke.strokeWidth = 0.006f * u
        fill.color = ic
        tmp.set(muteX - 0.010f * u, muteY - 0.022f * u, muteX + 0.010f * u, muteY + 0.005f * u)
        c.drawRoundRect(tmp, 0.010f * u, 0.010f * u, fill)
        tmp.set(muteX - 0.018f * u, muteY - 0.013f * u, muteX + 0.018f * u, muteY + 0.018f * u)
        c.drawArc(tmp, 0f, 180f, false, stroke)
        c.drawLine(muteX, muteY + 0.018f * u, muteX, muteY + 0.027f * u, stroke)
        if (on) {
            c.drawLine(muteX - 0.024f * u, muteY - 0.024f * u, muteX + 0.024f * u, muteY + 0.024f * u, stroke)
        }
    }

    private fun drawTouchpad(c: Canvas) {
        val r = tpadRect
        val rad = 0.03f * h
        fill.color = 0xFF0C0E12.toInt()
        c.drawRoundRect(r, rad, rad, fill)
        stroke.color = C_EDGE_LIGHT
        stroke.strokeWidth = 0.004f * h
        c.drawRoundRect(r, rad, rad, stroke)
        label(c, if (trackpadMode) "PC TRACKPAD" else "TOUCHPAD", r.centerX(), r.bottom - 0.035f * h, 0.022f * h, 0x55FFFFFF)
        val s = state
        fill.color = withAlpha(C_ACCENT, 200)
        if (s.t1Active) c.drawCircle(r.left + s.t1x * r.width(), r.top + s.t1y * r.height(), 0.03f * h, fill)
        if (s.t2Active) c.drawCircle(r.left + s.t2x * r.width(), r.top + s.t2y * r.height(), 0.03f * h, fill)
    }

    private fun drawStrip(c: Canvas, r: RectF, col: Int) {
        val g = 0.008f * h
        tmp.set(r.left - g, r.top - g, r.right + g, r.bottom + g)
        fill.color = withAlpha(col, 60)
        c.drawRoundRect(tmp, 0.02f * h, 0.02f * h, fill)
        fill.color = col
        c.drawRoundRect(r, r.width() / 2f, r.width() / 2f, fill)
    }

    private fun drawPlayerLeds(c: Canvas) {
        for (i in 0 until 4) {
            val cx = 0.5f * w + (i - 1.5f) * ledGap
            val lit = i < player
            if (lit) {
                fill.color = withAlpha(C_WHITE, 70)
                c.drawCircle(cx, ledY, ledR * 2.1f, fill)
            }
            fill.color = if (lit) C_WHITE else 0xFF2A2D35.toInt()
            c.drawCircle(cx, ledY, ledR, fill)
        }
    }

    private fun drawDpad(c: Canvas, b: Int) {
        val a = dpadArm
        val r = dpadR
        val cx = dpadCx
        val cy = dpadCy
        val rad = 0.025f * h
        arm(c, cx - a, cy - r, cx + a, cy, has(b, Btn.DPAD_UP), rad)
        arm(c, cx - a, cy, cx + a, cy + r, has(b, Btn.DPAD_DOWN), rad)
        arm(c, cx - r, cy - a, cx, cy + a, has(b, Btn.DPAD_LEFT), rad)
        arm(c, cx, cy - a, cx + r, cy + a, has(b, Btn.DPAD_RIGHT), rad)
        tmp.set(cx - a, cy - a, cx + a, cy + a)
        fill.color = C_WHITE
        c.drawRect(tmp, fill)

        for (k in 0 until 4) {
            c.save()
            c.rotate(k * 90f, cx, cy)
            path.reset()
            path.moveTo(cx, cy - r + 0.04f * h)
            path.lineTo(cx - 0.022f * h, cy - r + 0.075f * h)
            path.lineTo(cx + 0.022f * h, cy - r + 0.075f * h)
            path.close()
            fill.color = if (has(b, dpadMasks[k])) C_WHITE else C_TEXT_DARK
            c.drawPath(path, fill)
            c.restore()
        }
    }

    private fun arm(c: Canvas, l: Float, t: Float, r: Float, bt: Float, pressed: Boolean, rad: Float) {
        tmp.set(l, t + 0.005f * h, r, bt + 0.005f * h)
        fill.color = C_SHADOW
        c.drawRoundRect(tmp, rad, rad, fill)
        tmp.set(l, t, r, bt)
        fill.color = if (pressed) C_ACCENT else C_WHITE
        c.drawRoundRect(tmp, rad, rad, fill)
        stroke.color = C_EDGE_DARK
        stroke.strokeWidth = 0.004f * h
        c.drawRoundRect(tmp, rad, rad, stroke)
    }

    private fun drawFace(c: Canvas, b: Int) {
        drawFaceBtn(c, faceCx, faceCy - faceOff, has(b, Btn.TRIANGLE), C_TRI, 0)
        drawFaceBtn(c, faceCx + faceOff, faceCy, has(b, Btn.CIRCLE), C_CIRCLE, 1)
        drawFaceBtn(c, faceCx, faceCy + faceOff, has(b, Btn.CROSS), C_CROSS, 2)
        drawFaceBtn(c, faceCx - faceOff, faceCy, has(b, Btn.SQUARE), C_SQUARE, 3)
    }

    private fun drawFaceBtn(c: Canvas, cx: Float, cy: Float, pressed: Boolean, color: Int, kind: Int) {
        val r = if (pressed) faceR * 0.94f else faceR
        if (pressed) {
            fill.color = withAlpha(color, 70)
            c.drawCircle(cx, cy, faceR * 1.2f, fill)
        } else {
            fill.color = C_SHADOW
            c.drawCircle(cx, cy + 0.006f * h, r, fill)
        }
        fill.color = if (pressed) C_BTN_DOWN else C_WHITE
        c.drawCircle(cx, cy, r, fill)
        stroke.color = if (pressed) color else C_EDGE_DARK
        stroke.strokeWidth = 0.005f * h
        c.drawCircle(cx, cy, r, stroke)

        stroke.color = color
        stroke.strokeWidth = 0.012f * h
        val s = faceR * 0.42f
        when (kind) {
            0 -> {
                path.reset()
                path.moveTo(cx, cy - s)
                path.lineTo(cx + s * 0.95f, cy + s * 0.75f)
                path.lineTo(cx - s * 0.95f, cy + s * 0.75f)
                path.close()
                c.drawPath(path, stroke)
            }
            1 -> c.drawCircle(cx, cy, s * 0.95f, stroke)
            2 -> {
                c.drawLine(cx - s * 0.85f, cy - s * 0.85f, cx + s * 0.85f, cy + s * 0.85f, stroke)
                c.drawLine(cx - s * 0.85f, cy + s * 0.85f, cx + s * 0.85f, cy - s * 0.85f, stroke)
            }
            else -> {
                tmp.set(cx - s * 0.85f, cy - s * 0.85f, cx + s * 0.85f, cy + s * 0.85f)
                c.drawRect(tmp, stroke)
            }
        }
    }

    private fun drawStick(c: Canvas, cx: Float, cy: Float, kx: Float, ky: Float, clicked: Boolean) {
        fill.color = 0xFF0D0F13.toInt()
        c.drawCircle(cx, cy, stickBase, fill)
        stroke.color = C_EDGE_LIGHT
        stroke.strokeWidth = 0.004f * h
        c.drawCircle(cx, cy, stickBase, stroke)
        c.drawCircle(cx, cy, stickMax + knobR * 0.1f, stroke)

        c.save()
        c.translate(cx + kx, cy + ky)
        fill.shader = knobShader
        c.drawCircle(0f, 0f, knobR, fill)
        fill.shader = null
        stroke.color = if (clicked) C_ACCENT else 0x55FFFFFF
        stroke.strokeWidth = if (clicked) 0.008f * h else 0.004f * h
        c.drawCircle(0f, 0f, knobR, stroke)
        stroke.color = 0x33FFFFFF
        stroke.strokeWidth = 0.003f * h
        c.drawCircle(0f, 0f, knobR * 0.55f, stroke)
        c.restore()
    }
}
