package com.zxt.keymapper

import android.content.Context
import org.json.JSONArray

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("keymapper", Context.MODE_PRIVATE)

    fun profiles(c: Context): MutableList<Profile> {
        val s = prefs(c).getString("profiles", null) ?: return mutableListOf(Profile("Default"))
        return try {
            val arr = JSONArray(s)
            val list = mutableListOf<Profile>()
            for (i in 0 until arr.length()) list.add(Profile.fromJson(arr.getJSONObject(i)))
            if (list.isEmpty()) list.add(Profile("Default"))
            list
        } catch (e: Exception) {
            mutableListOf(Profile("Default"))
        }
    }

    fun saveProfiles(c: Context, list: List<Profile>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(c).edit().putString("profiles", arr.toString()).apply()
    }

    fun activeName(c: Context): String = prefs(c).getString("active", "Default") ?: "Default"

    fun setActive(c: Context, name: String) {
        prefs(c).edit().putString("active", name).apply()
    }

    fun active(c: Context): Profile {
        val all = profiles(c)
        return all.firstOrNull { it.name == activeName(c) } ?: all.first()
    }

    fun saveProfile(c: Context, p: Profile) {
        val all = profiles(c)
        val i = all.indexOfFirst { it.name == p.name }
        if (i >= 0) all[i] = p else all.add(p)
        saveProfiles(c, all)
    }

    fun showMarkers(c: Context): Boolean = prefs(c).getBoolean("markers", true)

    fun setShowMarkers(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("markers", v).apply()
    }

    fun pauseKey(c: Context): Int =
        prefs(c).getInt("pauseKey", android.view.KeyEvent.KEYCODE_GRAVE)

    fun setPauseKey(c: Context, k: Int) {
        prefs(c).edit().putInt("pauseKey", k).apply()
    }

    fun aimKey(c: Context): Int =
        prefs(c).getInt("aimKey", android.view.KeyEvent.KEYCODE_SHIFT_LEFT)

    fun setAimKey(c: Context, k: Int) {
        prefs(c).edit().putInt("aimKey", k).apply()
    }

    fun hideKey(c: Context): Int =
        prefs(c).getInt("hideKey", android.view.KeyEvent.KEYCODE_F2)

    fun setHideKey(c: Context, k: Int) {
        prefs(c).edit().putInt("hideKey", k).apply()
    }

    fun master(c: Context): Boolean = prefs(c).getBoolean("master", true)

    fun setMaster(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("master", on).apply()
    }

    fun aimButton(c: Context): Boolean = prefs(c).getBoolean("aimButton", false)

    fun setAimButton(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("aimButton", on).apply()
    }

    fun keyLayer(c: Context): Boolean = prefs(c).getBoolean("keyLayer", false)

    fun setKeyLayer(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("keyLayer", on).apply()
    }

    fun scopeGame(c: Context): Boolean = prefs(c).getBoolean("scopeGame", false)

    fun setScopeGame(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("scopeGame", on).apply()
    }

    fun keepAlive(c: Context): Boolean = prefs(c).getBoolean("keepAlive", false)

    fun setKeepAlive(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("keepAlive", on).apply()
    }
}
