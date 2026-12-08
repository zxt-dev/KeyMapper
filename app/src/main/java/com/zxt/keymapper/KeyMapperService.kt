package com.zxt.keymapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

class KeyMapperService : AccessibilityService() {

    companion object {
        var instance: KeyMapperService? = null

        // true while the KeyMapper app screen is open, so typing / picking keys there is not hijacked
        @Volatile
        var uiOpen = false

        // key diagnostics shown in the Settings tab
        @Volatile
        var keysSeen = 0

        @Volatile
        var windowKeysSeen = 0

        @Volatile
        var lastKeyName = ""

        @Volatile
        var aimStatus = "Aim mode not started yet"
    }

    lateinit var engine: TouchEngine
    lateinit var macros: MacroRunner
    lateinit var aim: MouseAim
    lateinit var overlay: OverlayManager
    var profile: Profile = Profile("Default")
    private var active = true
    private val handler = Handler(Looper.getMainLooper())
    private val joyKeys = HashMap<Int, MutableSet<Int>>()
    private val rapid = HashMap<Int, Runnable>()
    private var pauseKey = KeyEvent.KEYCODE_GRAVE
    private var aimKey = KeyEvent.KEYCODE_SHIFT_LEFT
    private var hideKey = KeyEvent.KEYCODE_F2
    var master = true
        private set
    private var aimOn = false
    private var fgPkg = ""
    private var scopeGame = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        // make sure hardware key events are routed to this service
        val info = serviceInfo
        if (info != null) {
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            serviceInfo = info
        }
        engine = TouchEngine(this)
        macros = MacroRunner(engine, handler) { profile.macroSpeed }
        aim = MouseAim(this)
        overlay = OverlayManager(this)
        profile = Store.active(this)
        pauseKey = Store.pauseKey(this)
        aimKey = Store.aimKey(this)
        hideKey = Store.hideKey(this)
        master = Store.master(this)
        scopeGame = Store.scopeGame(this)
        if (Store.keepAlive(this)) startKeepAlive(this)
        if (master) {
            overlay.showFab()
            overlay.refreshMarkers()
            overlay.refreshKeyLayer()
        }
    }

    fun reload() {
        releaseAllState()
        profile = Store.active(this)
        pauseKey = Store.pauseKey(this)
        aimKey = Store.aimKey(this)
        hideKey = Store.hideKey(this)
        master = Store.master(this)
        scopeGame = Store.scopeGame(this)
        if (master) overlay.refreshMarkers()
        overlay.refreshKeyLayer()
    }

    fun testMacro(m: Macro) {
        macros.start(m, false)
    }

    private fun releaseAllState() {
        stopAim()
        macros.stopAll()
        engine.releaseAll()
        joyKeys.clear()
        rapid.values.forEach { handler.removeCallbacks(it) }
        rapid.clear()
    }

    /** Master switch: off = everything stops and the overlay disappears, saved layouts are kept. */
    fun setMaster(on: Boolean) {
        master = on
        Store.setMaster(this, on)
        if (on) {
            overlay.setHidden(false)
            overlay.refreshKeyLayer()
            Toast.makeText(this, "KeyMapper is ON", Toast.LENGTH_SHORT).show()
        } else {
            releaseAllState()
            overlay.removeAll()
            Toast.makeText(this, "KeyMapper shut off. Open the app to turn it back on.", Toast.LENGTH_LONG).show()
        }
    }

    fun toggleHidden() {
        overlay.setHidden(!overlay.hidden)
        val msg = if (overlay.hidden) "Overlay hidden. Press " + Keys.name(hideKey) + " to show it" else "Overlay shown"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    fun stopAim() {
        if (!aimOn) return
        aimOn = false
        aim.stop()
        overlay.setAim(false)
    }

    fun aimFailed() {
        aimOn = false
        aimStatus = "FAILED: Android refused mouse capture. Allow Display over other apps in Settings and try again"
        aim.stop()
        Toast.makeText(this, "Could not capture the mouse on this phone", Toast.LENGTH_LONG).show()
    }

    fun toggleAim() {
        if (!master && !aimOn) {
            Toast.makeText(this, "KeyMapper is shut off. Turn it on in Settings.", Toast.LENGTH_LONG).show()
            return
        }
        if (aimOn) {
            stopAim()
            Toast.makeText(this, "Aim mode OFF", Toast.LENGTH_SHORT).show()
            return
        }
        if (!profile.aimFree && profile.mappings.none { it.type == MType.AIM }) {
            aimStatus = "Not started: this profile has no Aim area (or switch to Free aim)"
            Toast.makeText(this, "Add an Aim area in the editor first", Toast.LENGTH_LONG).show()
            return
        }
        aimOn = true
        aimStatus = "Started, waiting for Android to give KeyMapper the mouse"
        aim.start()
        overlay.setAim(true)
        Toast.makeText(this, if (profile.aimFree) "Free aim ON" else "Aim lock ON", Toast.LENGTH_SHORT).show()
    }

    private fun toggleActive() {
        active = !active
        if (!active) releaseAllState()
        Toast.makeText(this, if (active) "KeyMapper: ON" else "KeyMapper: PAUSED", Toast.LENGTH_SHORT).show()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            keysSeen++
            lastKeyName = Keys.name(event.keyCode)
        }
        return handleKey(event)
    }

    /** Keys that arrive through a focused KeyMapper window instead of the accessibility filter. */
    fun windowKey(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            windowKeysSeen++
            lastKeyName = Keys.name(event.keyCode)
        }
        return handleKey(event)
    }

    private fun handleKey(event: KeyEvent): Boolean {
        if (!master) return false
        if (overlay.isEditing) return overlay.onKey(event)
        if (uiOpen) return false
        val gamePkg = profile.packageName
        if (scopeGame && gamePkg != null && fgPkg.isNotEmpty() && fgPkg != gamePkg) return false
        val kc = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN

        // ` (backtick) pauses / resumes all mappings
        if (pauseKey != 0 && kc == pauseKey) {
            if (down && event.repeatCount == 0) toggleActive()
            return true
        }
        if (aimKey != 0 && (kc == aimKey || (aimKey == KeyEvent.KEYCODE_SHIFT_LEFT && kc == KeyEvent.KEYCODE_SHIFT_RIGHT))) {
            if (down && event.repeatCount == 0) toggleAim()
            return true
        }
        if (hideKey != 0 && kc == hideKey) {
            if (down && event.repeatCount == 0) toggleHidden()
            return true
        }
        if (!active || kc == 0) return false

        for (mc in profile.macros) {
            if (mc.key == kc) {
                macroKey(mc, down, event.repeatCount)
                return true
            }
        }
        for (m in profile.mappings) {
            if (m.type == MType.JOYSTICK) {
                if (kc == m.up || kc == m.down || kc == m.left || kc == m.right) {
                    joystick(m, kc, down)
                    return true
                }
            } else if (m.key == kc) {
                button(m, down, event.repeatCount)
                return true
            }
        }
        return false
    }

    private fun macroKey(mc: Macro, down: Boolean, repeat: Int) {
        when (mc.mode) {
            MMode.ONCE -> if (down && repeat == 0) macros.start(mc, false)
            MMode.HOLD_LOOP -> {
                if (down && repeat == 0) macros.start(mc, true)
                else if (!down) macros.stop(mc.id)
            }
            MMode.TOGGLE -> {
                if (down && repeat == 0) {
                    if (macros.isRunning(mc.id)) macros.stop(mc.id) else macros.start(mc, true)
                }
            }
        }
    }

    private fun button(m: Mapping, down: Boolean, repeat: Int) {
        if (down) {
            if (repeat > 0) return
            when (m.type) {
                MType.TAP -> engine.tap(m.id, m.x, m.y, profile.tapHold)
                MType.HOLD -> engine.down(m.id, m.x, m.y)
                MType.RAPID -> startRapid(m)
                else -> {}
            }
        } else {
            when (m.type) {
                MType.HOLD -> engine.up(m.id)
                MType.RAPID -> stopRapid(m.id)
                else -> {}
            }
        }
    }

    private fun startRapid(m: Mapping) {
        if (rapid.containsKey(m.id)) return
        val r = object : Runnable {
            override fun run() {
                engine.tap(m.id, m.x, m.y, 30L)
                handler.postDelayed(this, m.interval)
            }
        }
        rapid[m.id] = r
        r.run()
    }

    private fun stopRapid(id: Int) {
        rapid.remove(id)?.let { handler.removeCallbacks(it) }
    }

    private fun joystick(m: Mapping, kc: Int, down: Boolean) {
        val set = joyKeys.getOrPut(m.id) { mutableSetOf() }
        if (down) set.add(kc) else set.remove(kc)

        if (set.isEmpty()) {
            if (engine.isDown(m.id)) {
                engine.move(m.id, m.x, m.y)
                engine.up(m.id)
            }
            return
        }
        if (!engine.isDown(m.id)) {
            engine.down(m.id, m.x, m.y)
            handler.postDelayed({
                val s = joyKeys[m.id]
                if (s != null && s.isNotEmpty() && engine.isDown(m.id)) {
                    val t = joyTarget(m, s)
                    engine.move(m.id, t.first, t.second)
                }
            }, 60L)
        } else {
            val t = joyTarget(m, set)
            engine.move(m.id, t.first, t.second)
        }
    }

    private fun joyTarget(m: Mapping, set: Set<Int>): Pair<Float, Float> {
        var dx = 0f
        var dy = 0f
        if (set.contains(m.left)) dx -= 1f
        if (set.contains(m.right)) dx += 1f
        if (set.contains(m.up)) dy -= 1f
        if (set.contains(m.down)) dy += 1f
        if (dx != 0f && dy != 0f) {
            dx *= 0.7071f
            dy *= 0.7071f
        }
        return Pair(m.x + dx * m.size * profile.joyX, m.y + dy * m.size * profile.joyY)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::overlay.isInitialized) overlay.refreshMarkers()
    }

    // When a connected game comes to the front, switch to its profile automatically.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "android" || pkg == fgPkg || isIme(pkg)) return
        fgPkg = pkg
        val match = Store.profiles(this).firstOrNull { it.packageName == pkg } ?: return
        if (match.name != profile.name) {
            Store.setActive(this, match.name)
            reload()
        }
    }
    private fun isIme(pkg: String): Boolean {
        return try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.any { it.packageName == pkg }
        } catch (e: Exception) {
            false
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (::overlay.isInitialized) overlay.removeAll()
        instance = null
        return super.onUnbind(intent)
    }
}
