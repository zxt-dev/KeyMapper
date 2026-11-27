package com.zxt.keymapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/** Draws buttons / joysticks. Used by the editor and by the in-game markers. */
class MappingPainter(private val d: Float) {
    val r = 28 * d
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 13 * d
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun colorOf(m: Mapping, sel: Boolean): Int {
        if (sel) return 0xFFFFC107.toInt()
        return when (m.type) {
            MType.TAP -> 0xFF2196F3.toInt()
            MType.HOLD -> 0xFF9C27B0.toInt()
            MType.RAPID -> 0xFFFF5722.toInt()
            MType.JOYSTICK -> 0xFF4CAF50.toInt()
        }
    }

    fun draw(c: Canvas, m: Mapping, ox: Float, oy: Float, sel: Boolean, a: Int) {
        val cx = m.x - ox
        val cy = m.y - oy
        val col = colorOf(m, sel)
        txt.alpha = a
        if (m.type == MType.JOYSTICK) {
            fill.color = col; fill.alpha = a / 4
            c.drawCircle(cx, cy, m.size, fill)
            ring.color = col; ring.alpha = a
            c.drawCircle(cx, cy, m.size, ring)
            fill.color = col; fill.alpha = a
            c.drawCircle(cx, cy, r * 0.7f, fill)
            c.drawText(Keys.name(m.up).take(5), cx, cy - m.size + 20 * d, txt)
            c.drawText(Keys.name(m.down).take(5), cx, cy + m.size - 10 * d, txt)
            c.drawText(Keys.name(m.left).take(5), cx - m.size + 26 * d, cy + 5 * d, txt)
            c.drawText(Keys.name(m.right).take(5), cx + m.size - 26 * d, cy + 5 * d, txt)
        } else {
            fill.color = col; fill.alpha = a
            c.drawCircle(cx, cy, r, fill)
            ring.color = Color.WHITE; ring.alpha = a
            c.drawCircle(cx, cy, r, ring)
            c.drawText(Keys.name(m.key).take(5), cx, cy + 5 * d, txt)
            if (m.type != MType.TAP) c.drawText(m.type.name, cx, cy + r + 14 * d, txt)
        }
    }
}

/** Full-screen editor canvas: drag buttons, shows live X / Y. */
class EditorView(ctx: Context, val list: MutableList<Mapping>) : View(ctx) {
    var selected: Mapping? = null
    var assignStep = -1
    var onHint: (String) -> Unit = {}

    private val d = ctx.resources.displayMetrics.density
    private val painter = MappingPainter(d)
    private val loc = IntArray(2)
    private var dragging = false
    private var grabDx = 0f
    private var grabDy = 0f
    private val names = arrayOf("UP", "DOWN", "LEFT", "RIGHT")

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAAFFC107.toInt(); strokeWidth = 1.5f * d
    }
    private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6000000.toInt() }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 14 * d; textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        val ox = loc[0].toFloat()
        val oy = loc[1].toFloat()
        c.drawColor(0x55000000)
        for (m in list) painter.draw(c, m, ox, oy, m === selected, 220)
        val s = selected ?: return
        val cx = s.x - ox
        val cy = s.y - oy
        c.drawLine(0f, cy, width.toFloat(), cy, line)
        c.drawLine(cx, 0f, cx, height.toFloat(), line)
        val t = "X ${s.x.toInt()}   Y ${s.y.toInt()}"
        val tw = label.measureText(t)
        val top = (cy - painter.r - 46 * d).coerceAtLeast(4 * d)
        c.drawRect(cx - tw / 2 - 8 * d, top, cx + tw / 2 + 8 * d, top + 28 * d, box)
        c.drawText(t, cx, top + 20 * d, label)
    }

    private fun hit(x: Float, y: Float): Mapping? {
        for (m in list.reversed()) {
            val reach = if (m.type == MType.JOYSTICK) painter.r * 1.2f else painter.r + 8 * d
            if (hypot(m.x - x, m.y - y) <= reach) return m
        }
        return null
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val rx = e.rawX
        val ry = e.rawY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val h = hit(rx, ry)
                selected = h
                assignStep = -1
                if (h != null) {
                    dragging = true
                    grabDx = h.x - rx
                    grabDy = h.y - ry
                }
                refreshHint()
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val s = selected
                if (dragging && s != null) {
                    val (sw, sh) = Screen.size(context)
                    s.x = (rx + grabDx).coerceIn(0f, sw.toFloat())
                    s.y = (ry + grabDy).coerceIn(0f, sh.toFloat())
                    refreshHint()
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    fun add(type: MType) {
        val (sw, sh) = Screen.size(context)
        val nextId = (list.maxOfOrNull { it.id } ?: 0) + 1
        val m = Mapping(nextId, type, sw / 2f + (list.size % 6) * 35 * d, sh / 2f)
        if (type == MType.JOYSTICK) {
            m.up = KeyEvent.KEYCODE_W
            m.down = KeyEvent.KEYCODE_S
            m.left = KeyEvent.KEYCODE_A
            m.right = KeyEvent.KEYCODE_D
        }
        list.add(m)
        selected = m
        assignStep = -1
        refreshHint()
        invalidate()
    }

    fun deleteSelected() {
        val s = selected ?: return
        list.remove(s)
        selected = null
        assignStep = -1
        refreshHint()
        invalidate()
    }

    fun nudge(dx: Float, dy: Float) {
        val s = selected ?: return
        val (sw, sh) = Screen.size(context)
        s.x = (s.x + dx).coerceIn(0f, sw.toFloat())
        s.y = (s.y + dy).coerceIn(0f, sh.toFloat())
        refreshHint()
        invalidate()
    }

    fun adjust(dir: Int) {
        val s = selected ?: return
        when (s.type) {
            MType.JOYSTICK -> s.size = (s.size + 20f * dir).coerceIn(60f, 500f)
            MType.RAPID -> s.interval = (s.interval + 10L * dir).coerceIn(60L, 1000L)
            else -> {}
        }
        refreshHint()
        invalidate()
    }

    fun startAssign() {
        if (selected == null) {
            onHint("Select a button first, then press Key")
            return
        }
        assignStep = 0
        refreshHint()
    }

    fun onKey(e: KeyEvent): Boolean {
        val s = selected ?: return false
        if (assignStep < 0) return false
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        val kc = e.keyCode
        if (s.type == MType.JOYSTICK) {
            when (assignStep) {
                0 -> s.up = kc
                1 -> s.down = kc
                2 -> s.left = kc
                3 -> s.right = kc
            }
            assignStep++
            if (assignStep > 3) assignStep = -1
        } else {
            s.key = kc
            assignStep = -1
        }
        refreshHint()
        invalidate()
        return true
    }

    private fun describe(s: Mapping): String {
        val pos = "X ${s.x.toInt()}  Y ${s.y.toInt()}"
        return when (s.type) {
            MType.JOYSTICK ->
                "JOYSTICK  ${Keys.name(s.up)}/${Keys.name(s.down)}/${Keys.name(s.left)}/${Keys.name(s.right)} (up/down/left/right)  radius ${s.size.toInt()}  $pos"
            MType.RAPID -> "RAPID TAP  key ${Keys.name(s.key)}  every ${s.interval} ms  $pos"
            MType.HOLD -> "HOLD  key ${Keys.name(s.key)}  $pos"
            MType.TAP -> "TAP  key ${Keys.name(s.key)}  $pos"
        }
    }

    fun refreshHint() {
        val s = selected
        if (s != null && assignStep >= 0) {
            onHint(
                if (s.type == MType.JOYSTICK) "Press the key for ${names[assignStep]}..."
                else "Press the key for this button..."
            )
        } else if (s != null) {
            onHint(describe(s))
        } else {
            onHint("Tap a button to select it, drag to move. Add buttons from the bar below.")
        }
    }
}

/** Non-touchable overlay that shows button positions while playing. */
class MarkerView(ctx: Context, private val svc: KeyMapperService) : View(ctx) {
    private val painter = MappingPainter(ctx.resources.displayMetrics.density)
    private val loc = IntArray(2)

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        for (m in svc.profile.mappings) {
            painter.draw(c, m, loc[0].toFloat(), loc[1].toFloat(), false, 110)
        }
    }
}
