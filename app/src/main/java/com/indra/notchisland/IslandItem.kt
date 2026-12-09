package com.indra.notchisland

import android.graphics.Bitmap

/** What the shape can show. One entry per kind at a time. */
enum class IslandKind { MEDIA, CHARGING, TORCH, STOPWATCH, NOTIFICATION }

data class IslandItem(
    val kind: IslandKind,
    val title: String,
    val subtitle: String = "",
    val progress: Float = -1f,
    val accent: Int = 0xFF34C759.toInt(),
    val art: Bitmap? = null,
    val playing: Boolean = false
)
