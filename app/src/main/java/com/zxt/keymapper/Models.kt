package com.zxt.keymapper

import android.content.Context
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.WindowManager
import org.json.JSONArray
import org.json.JSONObject

enum class MType { TAP, HOLD, RAPID, JOYSTICK }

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

class Profile(var name: String, val mappings: MutableList<Mapping> = mutableListOf()) {
    fun nextId(): Int = (mappings.maxOfOrNull { it.id } ?: 0) + 1

    fun toJson(): JSONObject {
        val arr = JSONArray()
        mappings.forEach { arr.put(it.toJson()) }
        val o = JSONObject()
        o.put("name", name)
        o.put("mappings", arr)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Profile {
            val p = Profile(o.getString("name"))
            val a = o.optJSONArray("mappings")
            if (a != null) {
                for (i in 0 until a.length()) p.mappings.add(Mapping.fromJson(a.getJSONObject(i)))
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
