package com.indra.notchisland

import android.graphics.Bitmap

/** The four things the capsule can show. One entry per kind at a time. */
enum class IslandKind { MEDIA, CHARGING, TORCH, STOPWATCH }

/**
 * A single live item rendered inside the capsule.
 *
 * @param progress 0f..1f for battery level / media position, -1f when unknown
 * @param accent   colour used by the charging liquid and small highlights
 * @param art      album art for media
 */
data class IslandItem(
    val kind: IslandKind,
    val title: String,
    val subtitle: String = "",
    val progress: Float = -1f,
    val accent: Int = 0xFF34C759.toInt(),
    val art: Bitmap? = null,
    val playing: Boolean = false
)
