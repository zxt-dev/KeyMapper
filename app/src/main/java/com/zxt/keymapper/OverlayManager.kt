package com.zxt.keymapper

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class OverlayManager(private val svc: KeyMapperService) {

    private val wm = svc.getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager
    private val d = svc.resources.displayMetrics.density
    private var root: FrameLayout? = null
    private var editor: EditorView? = null
    private var markers: MarkerView? = null
    private var fab: TextView? = null

    val isEditing: Boolean get() = root != null

    fun onKey(e: android.view.KeyEvent): Boolean = editor?.onKey(e) ?: false

    private fun fullParams(touchable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return p
    }

    private fun safeRemove(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (e: Exception) { }
    }

    // ---- markers (play mode) ----
    fun refreshMarkers() {
        safeRemove(markers)
        markers = null
        if (isEditing) return
        if (!Store.showMarkers(svc)) return
        if (svc.profile.mappings.isEmpty()) return
        val v = MarkerView(svc, svc)
        wm.addView(v, fullParams(false))
        markers = v
    }

    // ---- floating button ----
    fun showFab() {
        if (fab != null) return
        val ctx = ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault)
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.OVAL
        bg.setColor(0x99000000.toInt())
        val v = TextView(ctx)
        v.text = "KM"
        v.textSize = 13f
        v.gravity = Gravity.CENTER
        v.setTextColor(Color.WHITE)
        v.background = bg
        val size = (44 * d).toInt()
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = 0
        lp.y = (120 * d).toInt()
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    if (moved) {
                        lp.x = ox + dx
                        lp.y = oy + dy
                        wm.updateViewLayout(v, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) openEditor()
                }
            }
            true
        }
        wm.addView(v, lp)
        fab = v
    }

    private fun hideFab() {
        safeRemove(fab)
        fab = null
    }

    fun removeAll() {
        safeRemove(root); root = null; editor = null
        safeRemove(markers); markers = null
        hideFab()
    }

    // ---- editor ----
    fun openEditor() {
        if (isEditing) return
        svc.engine.releaseAll()
        safeRemove(markers); markers = null
        hideFab()

        val work = svc.profile.mappings.map { it.copy() }.toMutableList()
        val ctx = ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault)
        val ev = EditorView(ctx, work)

        val hint = TextView(ctx)
        hint.setTextColor(Color.WHITE)
        hint.setBackgroundColor(0xCC000000.toInt())
        hint.textSize = 13f
        hint.gravity = Gravity.CENTER
        hint.setPadding((12 * d).toInt(), (28 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
        ev.onHint = { hint.text = it }

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(0xDD000000.toInt())
        bar.setPadding((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())

        fun add(label: String, action: () -> Unit) {
            val b = Button(ctx)
            b.text = label
            b.isAllCaps = false
            b.textSize = 12f
            b.minWidth = 0
            b.minimumWidth = 0
            b.setOnClickListener { action() }
            bar.addView(b)
        }

        add("+ Tap") { ev.add(MType.TAP) }
        add("+ Joystick") { ev.add(MType.JOYSTICK) }
        add("+ Hold") { ev.add(MType.HOLD) }
        add("+ Rapid") { ev.add(MType.RAPID) }
        add("Set key") { ev.startAssign() }
        add("<1") { ev.nudge(-1f, 0f) }
        add(">1") { ev.nudge(1f, 0f) }
        add("^1") { ev.nudge(0f, -1f) }
        add("v1") { ev.nudge(0f, 1f) }
        add("<10") { ev.nudge(-10f, 0f) }
        add(">10") { ev.nudge(10f, 0f) }
        add("^10") { ev.nudge(0f, -10f) }
        add("v10") { ev.nudge(0f, 10f) }
        add("Size -") { ev.adjust(-1) }
        add("Size +") { ev.adjust(1) }
        add("Delete") { ev.deleteSelected() }
        add("Save") {
            svc.profile.mappings.clear()
            svc.profile.mappings.addAll(ev.list)
            Store.saveProfile(svc, svc.profile)
            closeEditor()
        }
        add("Cancel") { closeEditor() }

        val scroll = HorizontalScrollView(ctx)
        scroll.addView(bar)

        val r = FrameLayout(ctx)
        r.addView(ev, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        r.addView(hint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        r.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        wm.addView(r, fullParams(true))
        root = r
        editor = ev
        ev.refreshHint()
    }

    private fun closeEditor() {
        safeRemove(root)
        root = null
        editor = null
        showFab()
        refreshMarkers()
    }
}
