package com.zxt.keymapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * Mouse aiming. While aim mode is on, the mouse is captured (cursor hidden, relative movement).
 * Movement drags a virtual finger inside the Aim area; when it reaches the edge the finger is
 * lifted and put back in the middle. Left / right click press the mapped click buttons.
 */
class MouseAim(private val svc: KeyMapperService) {
    private val handler = Handler(Looper.getMainLooper())
    private val idle = Runnable { release() }
    private var lastButtons = 0
    private var curId = -1
    private var alt = false
    private var px = 0f
    private var py = 0f

    private fun aimMapping(): Mapping? = svc.profile.mappings.firstOrNull { it.type == MType.AIM }
    private fun camId(m: Mapping): Int = 300000 + m.id * 2 + (if (alt) 1 else 0)
    private fun btnId(t: MType): Int = 310000 + t.ordinal

    fun onEvent(e: MotionEvent): Boolean {
        val now = e.buttonState
        val changed = now xor lastButtons
        if ((changed and MotionEvent.BUTTON_PRIMARY) != 0) {
            button(MType.MOUSE_L, (now and MotionEvent.BUTTON_PRIMARY) != 0)
        }
        if ((changed and MotionEvent.BUTTON_SECONDARY) != 0) {
            button(MType.MOUSE_R, (now and MotionEvent.BUTTON_SECONDARY) != 0)
        }
        lastButtons = now

        val act = e.actionMasked
        if (act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_HOVER_MOVE) {
            var dx = e.x
            var dy = e.y
            for (i in 0 until e.historySize) {
                dx += e.getHistoricalX(i)
                dy += e.getHistoricalY(i)
            }
            val a = aimMapping()
            if (a != null && (dx != 0f || dy != 0f)) move(a, dx, dy)
        }
        return true
    }

    private fun move(a: Mapping, dx: Float, dy: Float) {
        val p = svc.profile
        // mouse DPI normalises movement so the same sensitivity feels the same on any mouse
        val k = 800f / p.mouseDpi.coerceAtLeast(100f)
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
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) requestPointerCapture()
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        val a = svc.profile.mappings.firstOrNull { it.type == MType.AIM }
        if (a != null) c.drawCircle(a.x - loc[0], a.y - loc[1], a.size, ring)
        val w = 150 * d
        c.drawRoundRect(width / 2f - w / 2, 36 * d, width / 2f + w / 2, 66 * d, 15 * d, 15 * d, pill)
        c.drawText("AIM MODE ON", width / 2f, 56 * d, txt)
    }
}
