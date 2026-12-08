package com.zxt.keymapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * Mouse aiming. The mouse is captured (relative movement) while aim mode is on.
 *
 * Aim lock (middle): the cursor is locked, movement drags a virtual finger inside the Aim area and
 * the finger is put back in the middle when it reaches the edge. Left / right click press the
 * mapped click buttons.
 *
 * Free aim: a visible cursor moves freely over the screen. Left / right click touch where the
 * cursor is, and holding a button while moving drags (swipe).
 */
class MouseAim(private val svc: KeyMapperService) {
    private val handler = Handler(Looper.getMainLooper())
    private val idle = Runnable { release() }
    private var lastButtons = 0
    private var curId = -1
    private var alt = false
    var px = 0f
        private set
    var py = 0f
        private set
    var events = 0
        private set
    private var sw = 1080
    private var sh = 2400

    var free = false
        private set
    var cursorX = 0f
        private set
    var cursorY = 0f
        private set
    var onChanged: (() -> Unit)? = null

    private val freeL = 320000
    private val freeR = 320001

    private fun aimMapping(): Mapping? = svc.profile.mappings.firstOrNull { it.type == MType.AIM }
    private fun camId(m: Mapping): Int = 300000 + m.id * 2 + (if (alt) 1 else 0)
    private fun btnId(t: MType): Int = 310000 + t.ordinal

    fun start() {
        free = svc.profile.aimFree
        val sz = Screen.size(svc)
        sw = sz.first
        sh = sz.second
        cursorX = sw / 2f
        cursorY = sh / 2f
        lastButtons = 0
        events = 0
        px = 0f
        py = 0f
    }

    fun onEvent(e: MotionEvent): Boolean {
        events++
        val now = e.buttonState
        val changed = now xor lastButtons
        var dx = 0f
        var dy = 0f
        val act = e.actionMasked
        if (act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_HOVER_MOVE) {
            dx = e.x
            dy = e.y
            for (i in 0 until e.historySize) {
                dx += e.getHistoricalX(i)
                dy += e.getHistoricalY(i)
            }
        }
        val p1 = (changed and MotionEvent.BUTTON_PRIMARY) != 0
        val p2 = (changed and MotionEvent.BUTTON_SECONDARY) != 0
        val d1 = (now and MotionEvent.BUTTON_PRIMARY) != 0
        val d2 = (now and MotionEvent.BUTTON_SECONDARY) != 0

        if (free) {
            if (dx != 0f || dy != 0f) moveCursor(dx, dy)
            if (p1) freePress(freeL, d1)
            if (p2) freePress(freeR, d2)
        } else {
            if (p1) button(MType.MOUSE_L, d1)
            if (p2) button(MType.MOUSE_R, d2)
            val a = aimMapping()
            if (a != null && (dx != 0f || dy != 0f)) move(a, dx, dy)
        }
        lastButtons = now
        onChanged?.invoke()
        return true
    }

    private fun factor(): Float = 800f / svc.profile.mouseDpi.coerceAtLeast(100f)

    // ----- free aim -----
    private fun moveCursor(dx: Float, dy: Float) {
        val p = svc.profile
        val k = factor()
        cursorX = (cursorX + dx * p.mouseX * k).coerceIn(0f, sw.toFloat())
        cursorY = (cursorY + dy * p.mouseY * k).coerceIn(0f, sh.toFloat())
        if (svc.engine.isDown(freeL)) svc.engine.move(freeL, cursorX, cursorY)
        if (svc.engine.isDown(freeR)) svc.engine.move(freeR, cursorX, cursorY)
        onChanged?.invoke()
    }

    private fun freePress(id: Int, down: Boolean) {
        if (down) svc.engine.down(id, cursorX, cursorY) else svc.engine.up(id)
    }

    // ----- aim lock -----
    private fun move(a: Mapping, dx: Float, dy: Float) {
        val p = svc.profile
        val k = factor()
        if (curId < 0) {
            curId = camId(a)
            px = a.x
            py = a.y
            svc.engine.down(curId, px, py)
        }
        px += dx * p.mouseX * k
        py += dy * p.mouseY * k
        if (hypot(px - a.x, py - a.y) > a.size) {
            // lift this finger and start a new one in the middle
            svc.engine.up(curId)
            alt = !alt
            curId = camId(a)
            px = a.x
            py = a.y
            svc.engine.down(curId, px, py)
        } else {
            svc.engine.move(curId, px, py)
        }
        handler.removeCallbacks(idle)
        handler.postDelayed(idle, 250L)
    }

    private fun release() {
        if (curId >= 0) {
            svc.engine.up(curId)
            curId = -1
        }
    }

    private fun button(t: MType, down: Boolean) {
        val m = svc.profile.mappings.firstOrNull { it.type == t } ?: return
        if (down) svc.engine.down(btnId(t), m.x, m.y) else svc.engine.up(btnId(t))
    }

    fun stop() {
        handler.removeCallbacks(idle)
        release()
        svc.engine.up(btnId(MType.MOUSE_L))
        svc.engine.up(btnId(MType.MOUSE_R))
        svc.engine.up(freeL)
        svc.engine.up(freeR)
        lastButtons = 0
    }
}

/** Invisible full-screen window that holds mouse capture while aim mode is on. */
class AimView(ctx: Context, private val svc: KeyMapperService, private val aim: MouseAim) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * d
        color = 0x884DA3FF.toInt()
    }
    private val cursorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt() }
    private val cursorRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
        color = 0xFF4DA3FF.toInt()
    }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC141922.toInt() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13 * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val loc = IntArray(2)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setOnCapturedPointerListener { _, e -> aim.onEvent(e) }
        aim.onChanged = { invalidate() }
    }

    // if Android silently takes the mouse back (focus change, popup), ask for it again
    private val watchdog = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if (hasWindowFocus() && !hasPointerCapture()) {
                requestPointerCapture()
                KeyMapperService.aimStatus = "Mouse capture lost, retrying..."
            } else if (hasPointerCapture() && KeyMapperService.aimStatus.startsWith("Mouse capture lost")) {
                KeyMapperService.aimStatus = "Mouse capture OK again. Move the mouse."
            }
            postDelayed(this, 700L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postDelayed(watchdog, 1500L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(watchdog)
        aim.onChanged = null
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) requestPointerCapture()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (svc.windowKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        if (aim.free) {
            val cx = aim.cursorX - loc[0]
            val cy = aim.cursorY - loc[1]
            c.drawCircle(cx, cy, 6 * d, cursorFill)
            c.drawCircle(cx, cy, 13 * d, cursorRing)
        } else {
            val a = svc.profile.mappings.firstOrNull { it.type == MType.AIM }
            if (a != null) {
                val ax = a.x - loc[0]
                val ay = a.y - loc[1]
                c.drawCircle(ax, ay, a.size, ring)
                c.drawCircle(ax, ay, 5 * d, cursorFill)
                c.drawCircle(ax, ay, 12 * d, cursorRing)
                if (aim.px != 0f || aim.py != 0f) c.drawCircle(aim.px - loc[0], aim.py - loc[1], 7 * d, cursorFill)
            }
        }
        val w = 210 * d
        c.drawRoundRect(width / 2f - w / 2, 36 * d, width / 2f + w / 2, 66 * d, 15 * d, 15 * d, pill)
        c.drawText((if (aim.free) "FREE AIM" else "AIM LOCK") + ": " + aim.events + " mouse events", width / 2f, 56 * d, txt)
    }
}
