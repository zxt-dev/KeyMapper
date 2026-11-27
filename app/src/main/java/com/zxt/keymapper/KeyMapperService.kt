package com.zxt.keymapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

// One mapping: keyCode -> screen point (x, y)
data class KeyMap(val keyCode: Int, val x: Float, val y: Float)

class KeyMapperService : AccessibilityService() {

    // STEP 1: hardcoded test mapping. Key "F" taps (540, 1200).
    // Later: load this list from JSON / Room.
    private val mappings = listOf(
        KeyMap(KeyEvent.KEYCODE_F, 540f, 1200f)
    )

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val map = mappings.firstOrNull { it.keyCode == event.keyCode } ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            tap(map.x, map.y)
        }
        return true // consume the key so it doesn't reach the app
    }

    private fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 50)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
