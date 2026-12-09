package com.indra.notchisland

import android.content.Context
import android.content.SharedPreferences

/** Tiny settings store. No dependencies on purpose. */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("notch_island", Context.MODE_PRIVATE)

    /** User pressed "Start capsule" and the overlay service should be running. */
    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(value) = sp.edit().putBoolean("enabled", value).apply()

    /** Collapsed pill width = notch width × this. 1.9 keeps it comfortably wider than the notch. */
    var widthScale: Float
        get() = sp.getFloat("width_scale", 1.9f)
        set(value) = sp.edit().putFloat("width_scale", value).apply()

    /** How far the pill dips below the status bar, in dp. Gives it the "fat" look. */
    var extraHeightDp: Int
        get() = sp.getInt("extra_height_dp", 12)
        set(value) = sp.edit().putInt("extra_height_dp", value).apply()

    /** Width of the expanded card, in dp. */
    var expandedWidthDp: Int
        get() = sp.getInt("expanded_width_dp", 360)
        set(value) = sp.edit().putInt("expanded_width_dp", value).apply()
}
