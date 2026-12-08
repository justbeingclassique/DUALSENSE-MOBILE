package com.nigel.dualsense

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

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
private const val Z_L3 = 13
private const val Z_R3 = 14

private val C_BG_TOP = 0xFF0B0D12.toInt()
private val C_BG_BOTTOM = 0xFF171B25.toInt()
private val C_SHELL = 0xFF10131A.toInt()
private val C_EDGE = 0x33FFFFFF
private val C_TRACK = 0xFF1A1F2B.toInt()
private val C_BTN = 0xFF1E2430.toInt()
private val C_BTN_DOWN = 0xFF2C3446.toInt()
private val C_ACCENT = 0xFF4F8CFF.toInt()
private val C_TEXT = 0xFFB8C0D0.toInt()
private val C_WHITE = 0xFFFFFFFF.toInt()
private val C_TRI = 0xFF4DD0A1.toInt()
private val C_CIRCLE = 0xFFFF5A5F.toInt()
private val C_CROSS = 0xFF5B8CFF.toInt()
private val C_SQUARE = 0xFFE57BC6.toInt()
private val C_MUTE_ON = 0xFFFF8A00.toInt()

/**
 * The full-screen virtual controller. Every finger is tracked by its pointer id, so
 * any number of controls can be used at once. All state is rebuilt from the live
 * fingers on every touch event, which guarantees that releases are never missed.
 */
class ControllerView(context: Context) : View(context) {

    fun interface Listener {
        fun onState(state: ControllerState)
    }

    var listener: Listener? = null
    var haptics: HapticEngine? = null

    var deadzone = 0.10f
    var curve = StickCurve.EXPONENTIAL
    var curveExponent = 1.5f
    var triggerWall = 0.5f
    var doubleTapMs = 300L

    val state = ControllerState()

    // ---- pointer tracking ----
    private val active = BooleanArray(MAX_POINTERS)
    private val zone = IntArray(MAX_POINTERS)
    private val px = FloatArray(MAX_POINTERS)
    private val py = FloatArray(MAX_POINTERS)
    private val clickHeld = BooleanArray(MAX_POINTERS)
    private val lastStickDown = longArrayOf(-10000L, -10000L)
    private var muted = false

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
    private var l3X = 0f
    private var r3X = 0f
    private var l3Y = 0f
    private var l3R = 0f
    private val l2Rect = RectF()
    private val r2Rect = RectF()
    private val l1Rect = RectF()
    private val r1Rect = RectF()
    private val createRect = RectF()
    private val optionsRect = RectF()

    // ---- knob animation (pixels from stick centre) ----
    private var lTx = 0f
    private var lTy = 0f
    private var rTx = 0f
    private var rTy = 0f
    private var lKx = 0f
    private var lKy = 0f
    private var rKx = 0f
    private var rKy = 0f

    // ---- drawing helpers ----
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
    private var bgShader: Shader? = null
    private var knobShader: Shader? = null
    private val dpadMasks = intArrayOf(Btn.DPAD_UP, Btn.DPAD_RIGHT, Btn.DPAD_DOWN, Btn.DPAD_LEFT)

    override fun onSizeChanged(newW: Int, newH: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(newW, newH, oldW, oldH)
        w = newW.toFloat()
        h = newH.toFloat()

        dpadCx = 0.19f * w
        dpadCy = 0.46f * h
        dpadR = 0.20f * h
        dpadArm = 0.065f * h

        faceCx = 0.81f * w
        faceCy = dpadCy
        faceOff = 0.135f * h
        faceR = 0.08f * h

        lsCx = 0.33f * w
        lsCy = 0.75f * h
        rsCx = 0.67f * w
        rsCy = lsCy
        stickBase = 0.15f * h
        stickMax = 0.10f * h
        knobR = 0.075f * h

        psX = 0.5f * w
        psY = 0.50f * h
        psR = 0.05f * h
        muteX = 0.5f * w
        muteY = 0.70f * h
        muteR = 0.04f * h
        l3X = 0.41f * w
        r3X = 0.59f * w
        l3Y = 0.53f * h
        l3R = 0.033f * h

        l2Rect.set(0.03f * w, 0.06f * h, 0.10f * w, 0.46f * h)
        r2Rect.set(0.90f * w, 0.06f * h, 0.97f * w, 0.46f * h)
        l1Rect.set(0.12f * w, 0.06f * h, 0.26f * w, 0.18f * h)
        r1Rect.set(0.74f * w, 0.06f * h, 0.88f * w, 0.18f * h)
        createRect.set(0.395f * w, 0.22f * h, 0.465f * w, 0.30f * h)
        optionsRect.set(0.535f * w, 0.22f * h, 0.605f * w, 0.30f * h)

        bgShader = LinearGradient(0f, 0f, 0f, h, C_BG_TOP, C_BG_BOTTOM, Shader.TileMode.CLAMP)
        knobShader = RadialGradient(
            -knobR * 0.3f, -knobR * 0.3f, knobR * 1.4f,
            intArrayOf(0xFF4A5264.toInt(), 0xFF171B24.toInt()), null, Shader.TileMode.CLAMP
        )

        // Ask Android not to treat edge swipes as back gestures while playing.
        if (Build.VERSION.SDK_INT >= 29) {
            setSystemGestureExclusionRects(listOf(Rect(0, 0, newW, newH)))
        }
    }

    // =====================================================================
    // Touch handling
    // =====================================================================

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val id = e.getPointerId(idx)
                if (id < MAX_POINTERS) startPointer(id, e.getX(idx), e.getY(idx), e.eventTime)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    if (id < MAX_POINTERS && active[id]) {
                        px[id] = e.getX(i)
                        py[id] = e.getY(i)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                if (id < MAX_POINTERS) active[id] = false
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until MAX_POINTERS) active[i] = false
            }
        }
        recompute()
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) releaseAll()
    }

    /** Lifts every finger. Used on pause so nothing is left held down. */
    fun releaseAll() {
        for (i in 0 until MAX_POINTERS) active[i] = false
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

        if (z == Z_L_STICK || z == Z_R_STICK) {
            val s = if (z == Z_L_STICK) 0 else 1
            if (time - lastStickDown[s] <= doubleTapMs) {
                clickHeld[id] = true // double-tap and hold = L3 / R3
                lastStickDown[s] = -10000L
            } else {
                lastStickDown[s] = time
            }
        }
        if (z == Z_MUTE) muted = !muted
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
        consider(Z_FACE, faceCx, faceCy, faceOff + faceR * 1.3f)
        consider(Z_L_STICK, lsCx, lsCy, stickBase * 1.5f)
        consider(Z_R_STICK, rsCx, rsCy, stickBase * 1.5f)
        consider(Z_PS, psX, psY, psR * 1.4f)
        consider(Z_MUTE, muteX, muteY, muteR * 1.5f)
        consider(Z_L3, l3X, l3Y, l3R * 1.4f)
        consider(Z_R3, r3X, l3Y, l3R * 1.4f)
        if (best != Z_NONE) return best

        if (l2Rect.contains(x, y)) return Z_L2
        if (r2Rect.contains(x, y)) return Z_R2
        if (l1Rect.contains(x, y)) return Z_L1
        if (r1Rect.contains(x, y)) return Z_R1
        if (createRect.contains(x, y)) return Z_CREATE
        if (optionsRect.contains(x, y)) return Z_OPTIONS
        return Z_NONE
    }

    private fun faceMask(x: Float, y: Float): Int {
        val r = faceR * 1.3f
        var m = 0
        if (hypot(x - faceCx, y - (faceCy - faceOff)) <= r) m = m or Btn.TRIANGLE
        if (hypot(x - faceCx, y - (faceCy + faceOff)) <= r) m = m or Btn.CROSS
        if (hypot(x - (faceCx - faceOff), y - faceCy) <= r) m = m or Btn.SQUARE
        if (hypot(x - (faceCx + faceOff), y - faceCy) <= r) m = m or Btn.CIRCLE
        return m
    }

    /** Rebuilds the whole controller state from the fingers currently down. */
    private fun recompute() {
        var b = if (muted) Btn.MUTE else 0
        var lx = 0f
        var ly = 0f
        var rx = 0f
        var ry = 0f
        var l2 = 0f
        var r2 = 0f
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
                Z_L2 -> l2 = max(l2, ((y - l2Rect.top) / l2Rect.height()).coerceIn(0f, 1f))
                Z_R2 -> r2 = max(r2, ((y - r2Rect.top) / r2Rect.height()).coerceIn(0f, 1f))
                Z_CREATE -> b = b or Btn.CREATE
                Z_OPTIONS -> b = b or Btn.OPTIONS
                Z_PS -> b = b or Btn.PS
                Z_L3 -> b = b or Btn.L3
                Z_R3 -> b = b or Btn.R3
                Z_DPAD -> b = b or StickMath.dpadDirection(x - dpadCx, y - dpadCy, dpadR * 0.18f)
                Z_FACE -> b = b or faceMask(x, y)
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

        if (l2 >= 0.9f) b = b or Btn.L2
        if (r2 >= 0.9f) b = b or Btn.R2

        // Haptics: strong tick when a trigger crosses its tension wall, light tick for new buttons.
        val s = state
        val crossedWall = (l2 >= triggerWall && s.l2 < triggerWall) ||
            (r2 >= triggerWall && s.r2 < triggerWall)
        val newly = b and s.buttons.inv() and (Btn.L2 or Btn.R2).inv()
        if (crossedWall) haptics?.strongClick() else if (newly != 0) haptics?.click()

        s.buttons = b
        s.lx = lx
        s.ly = ly
        s.rx = rx
        s.ry = ry
        s.l2 = l2
        s.r2 = r2
        listener?.onState(s)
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

    override fun onDraw(canvas: Canvas) {
        if (w <= 0f) return
        val b = state.buttons

        fill.shader = bgShader
        fill.color = C_BG_TOP
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        tmp.set(0.012f * w, 0.025f * h, 0.988f * w, 0.975f * h)
        fill.color = C_SHELL
        canvas.drawRoundRect(tmp, 0.14f * h, 0.14f * h, fill)
        stroke.color = C_EDGE
        stroke.strokeWidth = 0.004f * h
        canvas.drawRoundRect(tmp, 0.14f * h, 0.14f * h, stroke)

        drawTrigger(canvas, l2Rect, state.l2, "L2")
        drawTrigger(canvas, r2Rect, state.r2, "R2")
        drawPill(canvas, l1Rect, "L1", has(b, Btn.L1))
        drawPill(canvas, r1Rect, "R1", has(b, Btn.R1))

        drawDpad(canvas, b)
        drawFace(canvas, b)

        lKx = ease(lKx, lTx)
        lKy = ease(lKy, lTy)
        rKx = ease(rKx, rTx)
        rKy = ease(rKy, rTy)
        drawStick(canvas, lsCx, lsCy, lKx, lKy, has(b, Btn.L3))
        drawStick(canvas, rsCx, rsCy, rKx, rKy, has(b, Btn.R3))

        drawPill(canvas, createRect, "CREATE", has(b, Btn.CREATE))
        drawPill(canvas, optionsRect, "OPTIONS", has(b, Btn.OPTIONS))
        drawRound(canvas, psX, psY, psR, "PS", has(b, Btn.PS), 0.04f)
        drawRound(canvas, l3X, l3Y, l3R, "L3", has(b, Btn.L3), 0.026f)
        drawRound(canvas, r3X, l3Y, l3R, "R3", has(b, Btn.R3), 0.026f)
        drawMute(canvas)

        if (lKx != lTx || lKy != lTy || rKx != rTx || rKy != rTy) postInvalidateOnAnimation()
    }

    private fun label(c: Canvas, text: String, cx: Float, cy: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        c.drawText(text, cx, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
    }

    private fun drawTrigger(c: Canvas, r: RectF, value: Float, name: String) {
        val rad = 0.02f * h
        fill.color = C_TRACK
        c.drawRoundRect(r, rad, rad, fill)
        if (value > 0f) {
            tmp.set(r.left, r.top, r.right, r.top + r.height() * value)
            fill.color = C_ACCENT
            c.drawRoundRect(tmp, rad, rad, fill)
        }
        val wallY = r.top + r.height() * triggerWall
        stroke.color = 0x88FFFFFF.toInt()
        stroke.strokeWidth = 0.004f * h
        c.drawLine(r.left + 0.012f * h, wallY, r.right - 0.012f * h, wallY, stroke)
        stroke.color = C_EDGE
        stroke.strokeWidth = 0.004f * h
        c.drawRoundRect(r, rad, rad, stroke)
        label(c, name, r.centerX(), r.bottom - 0.04f * h, 0.036f * h, C_WHITE)
    }

    private fun drawPill(c: Canvas, r: RectF, name: String, pressed: Boolean) {
        val rad = r.height() / 2f
        fill.color = if (pressed) C_ACCENT else C_BTN
        c.drawRoundRect(r, rad, rad, fill)
        stroke.color = C_EDGE
        stroke.strokeWidth = 0.004f * h
        c.drawRoundRect(r, rad, rad, stroke)
        label(c, name, r.centerX(), r.centerY(), 0.032f * h, if (pressed) C_WHITE else C_TEXT)
    }

    private fun drawRound(c: Canvas, cx: Float, cy: Float, r: Float, name: String, pressed: Boolean, textSize: Float) {
        fill.color = if (pressed) C_ACCENT else C_BTN
        c.drawCircle(cx, cy, r, fill)
        stroke.color = C_EDGE
        stroke.strokeWidth = 0.004f * h
        c.drawCircle(cx, cy, r, stroke)
        label(c, name, cx, cy, textSize * h, if (pressed) C_WHITE else C_TEXT)
    }

    private fun drawMute(c: Canvas) {
        val on = muted
        if (on) {
            fill.color = withAlpha(C_MUTE_ON, 60)
            c.drawCircle(muteX, muteY, muteR * 1.9f, fill)
            fill.color = withAlpha(C_MUTE_ON, 90)
            c.drawCircle(muteX, muteY, muteR * 1.45f, fill)
        }
        fill.color = C_BTN
        c.drawCircle(muteX, muteY, muteR, fill)
        stroke.color = if (on) C_MUTE_ON else C_EDGE
        stroke.strokeWidth = 0.005f * h
        c.drawCircle(muteX, muteY, muteR, stroke)

        // microphone icon
        val ic = if (on) C_MUTE_ON else C_TEXT
        val u = h
        stroke.color = ic
        stroke.strokeWidth = 0.006f * u
        fill.color = ic
        tmp.set(muteX - 0.011f * u, muteY - 0.024f * u, muteX + 0.011f * u, muteY + 0.006f * u)
        c.drawRoundRect(tmp, 0.011f * u, 0.011f * u, fill)
        tmp.set(muteX - 0.02f * u, muteY - 0.014f * u, muteX + 0.02f * u, muteY + 0.02f * u)
        c.drawArc(tmp, 0f, 180f, false, stroke)
        c.drawLine(muteX, muteY + 0.02f * u, muteX, muteY + 0.03f * u, stroke)
        if (on) {
            c.drawLine(muteX - 0.026f * u, muteY - 0.026f * u, muteX + 0.026f * u, muteY + 0.026f * u, stroke)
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
        fill.color = C_BTN
        c.drawRect(tmp, fill)

        for (k in 0 until 4) {
            c.save()
            c.rotate(k * 90f, cx, cy)
            path.reset()
            path.moveTo(cx, cy - r + 0.04f * h)
            path.lineTo(cx - 0.022f * h, cy - r + 0.075f * h)
            path.lineTo(cx + 0.022f * h, cy - r + 0.075f * h)
            path.close()
            fill.color = if (has(b, dpadMasks[k])) C_WHITE else C_TEXT
            c.drawPath(path, fill)
            c.restore()
        }
    }

    private fun arm(c: Canvas, l: Float, t: Float, r: Float, bt: Float, pressed: Boolean, rad: Float) {
        tmp.set(l, t, r, bt)
        fill.color = if (pressed) C_ACCENT else C_BTN
        c.drawRoundRect(tmp, rad, rad, fill)
        stroke.color = C_EDGE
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
            c.drawCircle(cx, cy, faceR * 1.25f, fill)
        }
        fill.color = if (pressed) C_BTN_DOWN else C_BTN
        c.drawCircle(cx, cy, r, fill)
        stroke.color = if (pressed) color else C_EDGE
        stroke.strokeWidth = 0.006f * h
        c.drawCircle(cx, cy, r, stroke)

        stroke.color = color
        stroke.strokeWidth = 0.013f * h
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
        fill.color = 0xFF0D1016.toInt()
        c.drawCircle(cx, cy, stickBase, fill)
        stroke.color = C_EDGE
        stroke.strokeWidth = 0.004f * h
        c.drawCircle(cx, cy, stickBase, stroke)
        c.drawCircle(cx, cy, stickMax, stroke)

        c.save()
        c.translate(cx + kx, cy + ky)
        fill.shader = knobShader
        c.drawCircle(0f, 0f, knobR, fill)
        fill.shader = null
        stroke.color = if (clicked) C_ACCENT else C_EDGE
        stroke.strokeWidth = if (clicked) 0.008f * h else 0.004f * h
        c.drawCircle(0f, 0f, knobR, stroke)
        stroke.color = C_EDGE
        stroke.strokeWidth = 0.003f * h
        c.drawCircle(0f, 0f, knobR * 0.55f, stroke)
        c.restore()
    }
}
