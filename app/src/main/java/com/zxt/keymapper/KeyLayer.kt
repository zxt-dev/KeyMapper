package com.zxt.keymapper

import android.content.Context
import android.view.KeyEvent
import android.view.View

/**
 * Tiny focusable window. When it has focus, hardware keys reach KeyMapper through the window
 * system, which is a second way in if the accessibility key filter does not deliver them.
 */
class KeyLayerView(ctx: Context, private val svc: KeyMapperService) : View(ctx) {
    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (svc.windowKey(event)) return true
        return super.dispatchKeyEvent(event)
    }
}
