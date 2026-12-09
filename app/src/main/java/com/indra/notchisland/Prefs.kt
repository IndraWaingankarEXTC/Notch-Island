package com.indra.notchisland

import android.content.Context
import android.content.SharedPreferences

/** Tiny settings store. No dependencies on purpose. */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("notch_island", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(value) = sp.edit().putBoolean("enabled", value).apply()

    /** Collapsed width = notch width × this. */
    var widthScale: Float
        get() = sp.getFloat("width_scale", 2.6f)
        set(value) = sp.edit().putFloat("width_scale", value).apply()

    /** How far the shape dips below the status bar, in dp. */
    var extraHeightDp: Int
        get() = sp.getInt("extra_height_dp", 14)
        set(value) = sp.edit().putInt("extra_height_dp", value).apply()

    var expandedWidthDp: Int
        get() = sp.getInt("expanded_width_dp", 360)
        set(value) = sp.edit().putInt("expanded_width_dp", value).apply()

    /** true = wide notch welded to the top edge, false = floating capsule. */
    var flushTop: Boolean
        get() = sp.getBoolean("flush_top", true)
        set(value) = sp.edit().putBoolean("flush_top", value).apply()

    /** Bottom corner radius of the notch shape, in dp. */
    var bottomRadiusDp: Int
        get() = sp.getInt("bottom_radius_dp", 24)
        set(value) = sp.edit().putInt("bottom_radius_dp", value).apply()

    /** Pushes the whole thing down, in dp. Useful if SystemUI draws above it. */
    var yOffsetDp: Int
        get() = sp.getInt("y_offset_dp", 0)
        set(value) = sp.edit().putInt("y_offset_dp", value).apply()

    /** Mirror other ongoing notifications. Off by default: too noisy for most people. */
    var showNotifications: Boolean
        get() = sp.getBoolean("show_notifications", false)
        set(value) = sp.edit().putBoolean("show_notifications", value).apply()

    /** 0 dark, 1 light, 2 glass. */
    var theme: Int
        get() = sp.getInt("theme", 0)
        set(value) = sp.edit().putInt("theme", value).apply()
}
