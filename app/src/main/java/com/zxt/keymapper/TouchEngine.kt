package com.zxt.keymapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper

/**
 * Keeps several fingers down at once (tap + joystick + hold ...).
 * Every ~40 ms it sends ONE gesture that contains one continued stroke per active finger.
 */
class TouchEngine(private val svc: AccessibilityService) {

    private class P(var x: Float, var y: Float) {
        var lastX = x
        var lastY = y
        var stroke: GestureDescription.StrokeDescription? = null
        var releasing = false
    }

    private class Seg(
        val id: Int,
        val p: P,
        val s: GestureDescription.StrokeDescription,
        val ended: Boolean,
        val tx: Float,
        val ty: Float
    )

    private val pts = LinkedHashMap<Int, P>()
    private var inFlight = false
    private val main = Handler(Looper.getMainLooper())
    private val segMs = 40L

    fun isDown(id: Int): Boolean = pts[id]?.releasing == false

    private var tomb = 900000000

    fun down(id: Int, x: Float, y: Float) {
        val p = pts[id]
        if (p != null && p.releasing) {
            // let the old finger finish lifting, then start a fresh one at the new spot
            pts.remove(id)
            pts[tomb++] = p
            pts[id] = P(x, y)
        } else if (p != null) {
            p.x = x
            p.y = y
        } else {
            pts[id] = P(x, y)
        }
        pump()
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = pts[id] ?: return
        p.x = x; p.y = y
    }

    fun up(id: Int) {
        val p = pts[id] ?: return
        p.releasing = true
        pump()
    }

    fun tap(id: Int, x: Float, y: Float, holdMs: Long = 60L) {
        down(id, x, y)
        main.postDelayed({ up(id) }, holdMs)
    }

    fun releaseAll() {
        pts.values.forEach { it.releasing = true }
        pump()
    }

    private fun pump() {
        if (inFlight || pts.isEmpty()) return
        val b = GestureDescription.Builder()
        val segs = ArrayList<Seg>()
        for ((id, p) in pts) {
            val path = Path()
            val ending = p.releasing
            val prev = p.stroke
            val s: GestureDescription.StrokeDescription
            if (prev == null) {
                path.moveTo(p.lastX, p.lastY)
                if (p.lastX != p.x || p.lastY != p.y) path.lineTo(p.x, p.y)
                s = GestureDescription.StrokeDescription(path, 0, segMs, !ending)
            } else {
                path.moveTo(p.lastX, p.lastY)
                path.lineTo(p.x, p.y)
                s = prev.continueStroke(path, 0, segMs, !ending)
            }
            b.addStroke(s)
            segs.add(Seg(id, p, s, ending, p.x, p.y))
        }
        inFlight = true
        val ok = svc.dispatchGesture(b.build(), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                inFlight = false
                for (sg in segs) {
                    sg.p.lastX = sg.tx
                    sg.p.lastY = sg.ty
                    if (sg.ended) {
                        if (sg.p.releasing) pts.entries.removeAll { it.value === sg.p } else sg.p.stroke = null
                    } else {
                        sg.p.stroke = sg.s
                    }
                }
                pump()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                inFlight = false
                for (sg in segs) sg.p.stroke = null
                val it = pts.entries.iterator()
                while (it.hasNext()) if (it.next().value.releasing) it.remove()
                main.postDelayed({ pump() }, 30)
            }
        }, main)
        if (!ok) {
            inFlight = false
            pts.clear()
        }
    }
}
