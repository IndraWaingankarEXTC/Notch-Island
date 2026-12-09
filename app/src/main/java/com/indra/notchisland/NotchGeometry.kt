package com.indra.notchisland

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.WindowManager

data class ScreenMetrics(
    val screenWidth: Int,
    val screenHeight: Int,
    val statusBarHeight: Int,
    /** Bounding rect of the physical cutout in screen pixels, or null if the system hides it. */
    val cutout: Rect?
)

object NotchGeometry {

    fun read(context: Context): ScreenMetrics {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = context.resources.displayMetrics
        var width = dm.widthPixels
        var height = dm.heightPixels
        var cut: Rect? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val metrics = wm.currentWindowMetrics
                width = metrics.bounds.width()
                height = metrics.bounds.height()
                val rect = metrics.windowInsets.displayCutout?.boundingRects?.firstOrNull()
                if (rect != null && rect.width() > 0 && rect.height() > 0) {
                    cut = Rect(rect)
                }
            } catch (ignored: Exception) {
            }
        }

        return ScreenMetrics(width, height, statusBarHeight(context), cut)
    }

    private fun statusBarHeight(context: Context): Int {
        val res = context.resources
        val id = res.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) res.getDimensionPixelSize(id) else 0
        return if (h > 0) h else (24f * res.displayMetrics.density).toInt()
    }
}
