package com.zxt.keymapper

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class OverlayManager(private val svc: KeyMapperService) {

    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val d = svc.resources.displayMetrics.density
    private var root: FrameLayout? = null
    private var editor: EditorView? = null
    private var markers: MarkerView? = null
    private var fab: TextView? = null
    private var aimFab: TextView? = null
    private var keyLayer: View? = null
    private var keyLayerSuspended = false
    private var aimView: AimView? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    var hidden = false
        private set

    private val cCard = 0xEE141922.toInt()
    private val cChip = 0xFF1E2430.toInt()
    private val cAccent = 0xFF7C5CFF.toInt()
    private val cTeal = 0xFF22D3A5.toInt()
    private val cDanger = 0xFFFF5C7A.toInt()
    private val cText = 0xFFEAF0F7.toInt()

    val isEditing: Boolean get() = root != null

    fun onKey(e: KeyEvent): Boolean = editor?.onKey(e) ?: false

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

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = radiusDp * d
        g.setColor(color)
        return g
    }

    private fun chip(ctx: Context, text: String, bg: Int, fg: Int, action: () -> Unit): TextView {
        val t = TextView(ctx)
        t.text = text
        t.setTextColor(fg)
        t.textSize = 13f
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        t.background = rounded(bg, 18f)
        t.setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
        t.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val m = (4 * d).toInt()
        lp.setMargins(m, m, m, m)
        t.layoutParams = lp
        return t
    }

    private fun hintView(ctx: Context): TextView {
        val h = TextView(ctx)
        h.setTextColor(cText)
        h.textSize = 13f
        h.gravity = Gravity.CENTER
        h.background = rounded(cCard, 18f)
        h.setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
        return h
    }

    private fun assemble(ctx: Context, canvas: View, hint: TextView, bar: LinearLayout): FrameLayout {
        val scroll = HorizontalScrollView(ctx)
        scroll.isHorizontalScrollBarEnabled = false
        scroll.background = rounded(cCard, 24f)
        bar.setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
        scroll.addView(bar)

        val r = KeyRoot(ctx) { e -> editor?.onKey(e) ?: false }
        r.addView(canvas, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val hlp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        hlp.topMargin = (36 * d).toInt()
        r.addView(hint, hlp)
        val slp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        val m = (10 * d).toInt()
        slp.setMargins(m, m, m, m)
        r.addView(scroll, slp)
        return r
    }

    // ---- markers (play mode) ----
    fun refreshMarkers() {
        safeRemove(markers)
        markers = null
        if (isEditing) return
        if (hidden || !Store.showMarkers(svc)) return
        if (svc.profile.mappings.isEmpty()) return
        val v = MarkerView(svc, svc)
        wm.addView(v, fullParams(false))
        markers = v
    }

    // ---- floating button ----
    fun showFab() {
        if (fab != null || hidden) return
        val ctx = ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault)
        val v = TextView(ctx)
        v.text = "KM"
        v.textSize = 13f
        v.typeface = Typeface.DEFAULT_BOLD
        v.gravity = Gravity.CENTER
        v.setTextColor(Color.WHITE)
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.OVAL
        bg.setColor(0xCC7C5CFF.toInt())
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
        var longFired = false
        val longRun = Runnable {
            longFired = true
            svc.toggleHidden()
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false
                    longFired = false
                    uiHandler.postDelayed(longRun, 600L)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    if (moved) uiHandler.removeCallbacks(longRun)
                    if (moved) {
                        lp.x = ox + dx
                        lp.y = oy + dy
                        wm.updateViewLayout(v, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    uiHandler.removeCallbacks(longRun)
                    if (!moved && !longFired) openEditor()
                }
            }
            true
        }
        wm.addView(v, lp)
        fab = v
        showAimFab(lp.y + (54 * d).toInt())
    }

    private fun hideFab() {
        safeRemove(fab)
        fab = null
        safeRemove(aimFab)
        aimFab = null
    }

    fun refreshAimButton() {
        safeRemove(aimFab)
        aimFab = null
        val f = fab ?: return
        if (hidden || isEditing) return
        val y = (f.layoutParams as? WindowManager.LayoutParams)?.y ?: (120 * d).toInt()
        showAimFab(y + (54 * d).toInt())
    }

    // optional second floating button: tap to start / stop mouse aim mode (backup for the Shift key)
    private fun showAimFab(y: Int) {
        if (aimFab != null || !Store.aimButton(svc)) return
        val ctx = ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault)
        val v = TextView(ctx)
        v.text = "AIM"
        v.textSize = 11f
        v.typeface = Typeface.DEFAULT_BOLD
        v.gravity = Gravity.CENTER
        v.setTextColor(Color.WHITE)
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.OVAL
        bg.setColor(0xCC4DA3FF.toInt())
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
        lp.y = y
        v.setOnClickListener { svc.toggleAim() }
        wm.addView(v, lp)
        aimFab = v
    }

    fun removeAll() {
        safeRemove(root); root = null; editor = null
        safeRemove(aimView); aimView = null
        safeRemove(keyLayer); keyLayer = null
        safeRemove(markers); markers = null
        hideFab()
    }

    // ---- instantly hide / show the on-screen overlay ----
    fun setHidden(h: Boolean) {
        hidden = h
        if (h) {
            safeRemove(markers)
            markers = null
            hideFab()
        } else if (!isEditing) {
            showFab()
            refreshMarkers()
        }
    }

    // ---- mouse aim capture ----
    fun suspendKeyLayer(s: Boolean) {
        keyLayerSuspended = s
        refreshKeyLayer()
    }

    /** Optional tiny focusable window that lets hardware keys reach KeyMapper directly. */
    fun refreshKeyLayer() {
        safeRemove(keyLayer)
        keyLayer = null
        if (!svc.master || keyLayerSuspended || !Store.keyLayer(svc)) return
        val v = KeyLayerView(svc, svc)
        val type = if (Settings.canDrawOverlays(svc)) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val p = WindowManager.LayoutParams(
            1, 1, type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        wm.addView(v, p)
        keyLayer = v
        v.post { v.requestFocus() }
    }

    fun setAim(on: Boolean) {
        safeRemove(aimView)
        aimView = null
        if (!on) {
            keyLayer?.post { keyLayer?.requestFocus() }
            return
        }
        tryAim(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, Settings.canDrawOverlays(svc))
    }

    // first try an accessibility window; if Android will not give it the mouse, retry as an overlay window
    private fun tryAim(type: Int, canRetry: Boolean) {
        val v = AimView(svc, svc, svc.aim)
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            flags,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, p)
        aimView = v
        v.post {
            v.requestFocus()
            v.requestPointerCapture()
        }
        v.postDelayed({
            if (aimView === v) {
                if (v.hasPointerCapture()) {
                    KeyMapperService.aimStatus = if (type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                        "Mouse capture OK (overlay window). Move the mouse."
                    else "Mouse capture OK (accessibility window). Move the mouse."
                } else {
                    safeRemove(v)
                    aimView = null
                    if (canRetry) tryAim(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, false) else svc.aimFailed()
                }
            }
        }, 1000L)
    }

    // ---- layout editor ----
    fun openEditor() {
        if (isEditing) return
        if (!svc.master) {
            Toast.makeText(svc, "KeyMapper is shut off. Turn it on in Settings.", Toast.LENGTH_LONG).show()
            return
        }
        svc.stopAim()
        svc.engine.releaseAll()
        svc.macros.stopAll()
        safeRemove(markers); markers = null
        hideFab()

        val work = svc.profile.mappings.map { it.copy() }.toMutableList()
        val ctx = ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault)
        val ev = EditorView(ctx, work)
        val hint = hintView(ctx)
        ev.onHint = { hint.text = it + (if (ev.lastKey.isEmpty()) "" else "\nLast key seen: " + ev.lastKey) }

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL

        fun add(label: String, bg: Int = cChip, fg: Int = cText, action: () -> Unit) {
            bar.addView(chip(ctx, label, bg, fg, action))
        }

        add("+ Tap") { ev.add(MType.TAP) }
        add("+ Joystick") { ev.add(MType.JOYSTICK) }
        add("+ Hold") { ev.add(MType.HOLD) }
        add("+ Rapid") { ev.add(MType.RAPID) }
        add("+ Aim area") { ev.add(MType.AIM) }
        add("+ L-click") { ev.add(MType.MOUSE_L) }
        add("+ R-click") { ev.add(MType.MOUSE_R) }
        add("Set key", cAccent, Color.WHITE) { ev.startAssign() }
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
        add("Delete", cDanger, Color.WHITE) { ev.deleteSelected() }
        add("Save", cTeal, 0xFF06241C.toInt()) {
            svc.profile.mappings.clear()
            svc.profile.mappings.addAll(ev.list)
            Store.saveProfile(svc, svc.profile)
            closeOverlay()
        }
        add("Cancel") { closeOverlay() }
        add("Shut off", cDanger, Color.WHITE) { svc.setMaster(false) }

        val r = assemble(ctx, ev, hint, bar)
        val lp = fullParams(true)
        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        if (Settings.canDrawOverlays(svc)) lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        wm.addView(r, lp)
        r.post { r.requestFocus() }
        root = r
        editor = ev
        ev.refreshHint()
    }

    // ---- macro recorder ----
    fun openRecorder() {
        if (isEditing) return
        if (!svc.master) {
            Toast.makeText(svc, "KeyMapper is shut off. Turn it on in Settings.", Toast.LENGTH_LONG).show()
            return
        }
        svc.stopAim()
        svc.engine.releaseAll()
        svc.macros.stopAll()
        safeRemove(markers); markers = null
        hideFab()

        val ctx = ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault)
        val rv = RecorderView(ctx)
        val hint = hintView(ctx)
        rv.onChange = { hint.text = it }

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.addView(chip(ctx, "Undo", cChip, cText) { rv.undo() })
        bar.addView(chip(ctx, "Clear", cChip, cText) { rv.clear() })
        bar.addView(chip(ctx, "Save macro", cTeal, 0xFF06241C.toInt()) {
            if (rv.steps.isEmpty()) {
                Toast.makeText(svc, "Nothing recorded yet", Toast.LENGTH_SHORT).show()
            } else {
                val mc = Macro(svc.profile.nextMacroId(), "Macro " + (svc.profile.macros.size + 1))
                mc.steps.addAll(rv.steps)
                svc.profile.macros.add(mc)
                Store.saveProfile(svc, svc.profile)
                closeOverlay()
                Toast.makeText(svc, "Saved. Open KeyMapper > Macros to set its key.", Toast.LENGTH_LONG).show()
            }
        })
        bar.addView(chip(ctx, "Cancel", cDanger, Color.WHITE) { closeOverlay() })

        val r = assemble(ctx, rv, hint, bar)
        wm.addView(r, fullParams(true))
        root = r
        editor = null
        rv.refresh()
    }

    private fun closeOverlay() {
        safeRemove(root)
        root = null
        editor = null
        showFab()
        refreshMarkers()
        refreshKeyLayer()
    }
}

/** Root of the editor window. Also catches hardware keys directly when the window has focus. */
private class KeyRoot(ctx: Context, private val onKey: (KeyEvent) -> Boolean) : FrameLayout(ctx) {
    init {
        isFocusableInTouchMode = true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (onKey(event)) return true
        return super.dispatchKeyEvent(event)
    }
}
