package com.example.fingerrandomizer

import android.content.Context
import android.content.SharedPreferences

class SettingsManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("finger_settings", Context.MODE_PRIVATE)

    fun saveMode(mode: Mode) {
        prefs.edit().putString("app_mode", mode.name).apply()
    }

    fun getMode(): Mode {
        val name = prefs.getString("app_mode", Mode.PICK_WINNER.name)
        return try { Mode.valueOf(name!!) } catch (e: Exception) { Mode.PICK_WINNER }
    }

    fun saveGroupCount(count: Int) {
        prefs.edit().putInt("group_count", count).apply()
    }

    fun getGroupCount(): Int = prefs.getInt("group_count", 2)

    fun saveAnimationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("animations_enabled", enabled).apply()
    }

    fun getAnimationsEnabled(): Boolean = prefs.getBoolean("animations_enabled", true)
}
