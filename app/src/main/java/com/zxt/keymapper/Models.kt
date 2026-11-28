package com.zxt.keymapper

import android.content.Context
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.WindowManager
import org.json.JSONArray
import org.json.JSONObject

enum class MType { TAP, HOLD, RAPID, JOYSTICK, AIM, MOUSE_L, MOUSE_R }
enum class MMode { ONCE, HOLD_LOOP, TOGGLE }
enum class StepType { TAP, SWIPE, WAIT }

class Mapping(var id: Int, var type: MType, var x: Float, var y: Float) {
    var key = 0
    var up = 0
    var down = 0
    var left = 0
    var right = 0
    var size = 150f        // joystick radius in px
    var interval = 100L    // rapid-tap interval in ms

    fun copy(): Mapping {
        val m = Mapping(id, type, x, y)
        m.key = key; m.up = up; m.down = down; m.left = left; m.right = right
        m.size = size; m.interval = interval
        return m
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id)
        o.put("type", type.name)
        o.put("x", x.toDouble())
        o.put("y", y.toDouble())
        o.put("key", key)
        o.put("up", up)
        o.put("down", down)
        o.put("left", left)
        o.put("right", right)
        o.put("size", size.toDouble())
        o.put("interval", interval)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Mapping {
            val m = Mapping(
                o.getInt("id"),
                MType.valueOf(o.getString("type")),
                o.getDouble("x").toFloat(),
                o.getDouble("y").toFloat()
            )
            m.key = o.optInt("key")
            m.up = o.optInt("up")
            m.down = o.optInt("down")
            m.left = o.optInt("left")
            m.right = o.optInt("right")
            m.size = o.optDouble("size", 150.0).toFloat()
            m.interval = o.optLong("interval", 100L)
            return m
        }
    }
}

/** One action inside a macro. TAP: x,y,ms(hold). SWIPE: x,y -> x2,y2 over ms. WAIT: ms. */
class Step(
    var type: StepType,
    var x: Float = 0f,
    var y: Float = 0f,
    var x2: Float = 0f,
    var y2: Float = 0f,
    var ms: Long = 100L
) {
    fun copy(): Step = Step(type, x, y, x2, y2, ms)

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("type", type.name)
        o.put("x", x.toDouble())
        o.put("y", y.toDouble())
        o.put("x2", x2.toDouble())
        o.put("y2", y2.toDouble())
        o.put("ms", ms)
        return o
    }

    companion object {
        fun wait(ms: Long) = Step(StepType.WAIT, ms = ms)
        fun tap(x: Float, y: Float, ms: Long) = Step(StepType.TAP, x, y, 0f, 0f, ms)
        fun swipe(x: Float, y: Float, x2: Float, y2: Float, ms: Long) = Step(StepType.SWIPE, x, y, x2, y2, ms)

        fun fromJson(o: JSONObject): Step = Step(
            StepType.valueOf(o.getString("type")),
            o.optDouble("x", 0.0).toFloat(),
            o.optDouble("y", 0.0).toFloat(),
            o.optDouble("x2", 0.0).toFloat(),
            o.optDouble("y2", 0.0).toFloat(),
            o.optLong("ms", 100L)
        )
    }
}

class Macro(var id: Int, var name: String) {
    var key = 0
    var mode = MMode.ONCE
    var loopDelay = 100L
    val steps = mutableListOf<Step>()

    fun totalMs(): Long {
        var t = 0L
        for (s in steps) t += s.ms
        return t
    }

    fun toJson(): JSONObject {
        val arr = JSONArray()
        steps.forEach { arr.put(it.toJson()) }
        val o = JSONObject()
        o.put("id", id)
        o.put("name", name)
        o.put("key", key)
        o.put("mode", mode.name)
        o.put("loopDelay", loopDelay)
        o.put("steps", arr)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Macro {
            val m = Macro(o.getInt("id"), o.optString("name", "Macro"))
            m.key = o.optInt("key")
            m.mode = try { MMode.valueOf(o.optString("mode", "ONCE")) } catch (e: Exception) { MMode.ONCE }
            m.loopDelay = o.optLong("loopDelay", 100L)
            val a = o.optJSONArray("steps")
            if (a != null) {
                for (i in 0 until a.length()) m.steps.add(Step.fromJson(a.getJSONObject(i)))
            }
            return m
        }
    }
}

class Profile(
    var name: String,
    val mappings: MutableList<Mapping> = mutableListOf(),
    val macros: MutableList<Macro> = mutableListOf()
) {
    var packageName: String? = null
    var joyX = 1f
    var joyY = 1f
    var tapHold = 60L
    var macroSpeed = 1f
    var mouseX = 1f
    var mouseY = 1f
    var mouseDpi = 800f
    var aimFree = false

    fun nextId(): Int = (mappings.maxOfOrNull { it.id } ?: 0) + 1
    fun nextMacroId(): Int = (macros.maxOfOrNull { it.id } ?: 0) + 1

    fun toJson(): JSONObject {
        val arr = JSONArray()
        mappings.forEach { arr.put(it.toJson()) }
        val marr = JSONArray()
        macros.forEach { marr.put(it.toJson()) }
        val o = JSONObject()
        o.put("name", name)
        o.put("mappings", arr)
        o.put("macros", marr)
        if (packageName != null) o.put("package", packageName)
        o.put("joyX", joyX.toDouble())
        o.put("joyY", joyY.toDouble())
        o.put("tapHold", tapHold)
        o.put("macroSpeed", macroSpeed.toDouble())
        o.put("mouseX", mouseX.toDouble())
        o.put("mouseY", mouseY.toDouble())
        o.put("mouseDpi", mouseDpi.toDouble())
        o.put("aimFree", aimFree)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Profile {
            val p = Profile(o.getString("name"))
            p.packageName = if (o.has("package")) o.getString("package") else null
            p.joyX = o.optDouble("joyX", 1.0).toFloat()
            p.joyY = o.optDouble("joyY", 1.0).toFloat()
            p.tapHold = o.optLong("tapHold", 60L)
            p.macroSpeed = o.optDouble("macroSpeed", 1.0).toFloat()
            p.mouseX = o.optDouble("mouseX", 1.0).toFloat()
            p.mouseY = o.optDouble("mouseY", 1.0).toFloat()
            p.mouseDpi = o.optDouble("mouseDpi", 800.0).toFloat()
            p.aimFree = o.optBoolean("aimFree", false)
            val a = o.optJSONArray("mappings")
            if (a != null) {
                for (i in 0 until a.length()) p.mappings.add(Mapping.fromJson(a.getJSONObject(i)))
            }
            val ma = o.optJSONArray("macros")
            if (ma != null) {
                for (i in 0 until ma.length()) p.macros.add(Macro.fromJson(ma.getJSONObject(i)))
            }
            return p
        }
    }
}

object Keys {
    fun name(code: Int): String =
        if (code == 0) "?" else KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
}

object Screen {
    @Suppress("DEPRECATION")
    fun size(ctx: Context): Pair<Int, Int> {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        return Pair(dm.widthPixels, dm.heightPixels)
    }
}
