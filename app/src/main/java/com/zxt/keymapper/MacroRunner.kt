package com.zxt.keymapper

import android.os.Handler
import android.os.SystemClock

/** Plays macros step by step using the shared TouchEngine. */
class MacroRunner(
    private val engine: TouchEngine,
    private val handler: Handler,
    private val speed: () -> Float
) {

    private class Run(val macro: Macro, val loop: Boolean) {
        var idx = 0
        var active = true
    }

    private val runs = HashMap<Int, Run>()

    private fun pid(m: Macro): Int = 100000 + m.id

    private fun sc(ms: Long): Long = (ms / speed().coerceIn(0.25f, 5f)).toLong().coerceAtLeast(1L)

    fun isRunning(id: Int): Boolean = runs.containsKey(id)

    fun start(m: Macro, loop: Boolean) {
        if (m.steps.isEmpty() || runs.containsKey(m.id)) return
        val r = Run(m, loop)
        runs[m.id] = r
        step(r)
    }

    fun stop(id: Int) {
        val r = runs.remove(id) ?: return
        r.active = false
        handler.removeCallbacksAndMessages(r)
        engine.up(pid(r.macro))
    }

    fun stopAll() {
        for (id in runs.keys.toList()) stop(id)
    }

    private fun later(r: Run, delay: Long, block: () -> Unit) {
        val at = SystemClock.uptimeMillis() + delay.coerceAtLeast(0L)
        handler.postAtTime({ if (r.active) block() }, r, at)
    }

    private fun step(r: Run) {
        if (!r.active) return
        val m = r.macro
        if (r.idx >= m.steps.size) {
            if (r.loop) {
                r.idx = 0
                later(r, m.loopDelay.coerceAtLeast(50L)) { step(r) }
            } else {
                runs.remove(m.id)
            }
            return
        }
        val s = m.steps[r.idx]
        r.idx++
        val p = pid(m)
        when (s.type) {
            StepType.WAIT -> later(r, sc(s.ms)) { step(r) }
            StepType.TAP -> {
                val hold = s.ms.coerceAtLeast(40L)
                engine.tap(p, s.x, s.y, hold)
                later(r, hold + 30L) { step(r) }
            }
            StepType.SWIPE -> {
                val dur = sc(s.ms).coerceAtLeast(80L)
                engine.down(p, s.x, s.y)
                val t0 = SystemClock.uptimeMillis() + 60L
                fun tick() {
                    val t = ((SystemClock.uptimeMillis() - t0).toFloat() / dur).coerceIn(0f, 1f)
                    engine.move(p, s.x + (s.x2 - s.x) * t, s.y + (s.y2 - s.y) * t)
                    if (t >= 1f) {
                        engine.up(p)
                        later(r, 60L) { step(r) }
                    } else {
                        later(r, 16L) { tick() }
                    }
                }
                later(r, 60L) { tick() }
            }
        }
    }
}
