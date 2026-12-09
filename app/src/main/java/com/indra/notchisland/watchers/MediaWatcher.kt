package com.indra.notchisland.watchers

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.indra.notchisland.IslandItem
import com.indra.notchisland.IslandKind
import com.indra.notchisland.IslandListenerService

/**
 * Reads the active media session. Needs notification access, otherwise
 * MediaSessionManager throws SecurityException and we simply report nothing.
 */
class MediaWatcher(
    context: Context,
    private val onItem: (IslandItem?) -> Unit
) {
    private val appContext: Context = context.applicationContext
    private val msm =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val component = ComponentName(context, IslandListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null
    private var started = false
    private var art: Bitmap? = null
    private var artKey: String? = null

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = emit()

        override fun onMetadataChanged(metadata: MediaMetadata?) = emit()

        override fun onSessionDestroyed() {
            try {
                controller?.unregisterCallback(this)
            } catch (ignored: Exception) {
            }
            controller = null
            onItem(null)
        }
    }

    fun start() {
        if (started) return
        if (!IslandListenerService.hasAccess(appContext)) return
        started = true
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            pick(msm.getActiveSessions(component))
        } catch (ignored: SecurityException) {
            started = false
        } catch (ignored: Exception) {
            started = false
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            msm.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (ignored: Exception) {
        }
        try {
            controller?.unregisterCallback(controllerCallback)
        } catch (ignored: Exception) {
        }
        controller = null
    }

    fun toggle() {
        val c = controller ?: return
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        try {
            if (playing) c.transportControls.pause() else c.transportControls.play()
        } catch (ignored: Exception) {
        }
    }

    fun next() {
        try {
            controller?.transportControls?.skipToNext()
        } catch (ignored: Exception) {
        }
    }

    fun previous() {
        try {
            controller?.transportControls?.skipToPrevious()
        } catch (ignored: Exception) {
        }
    }

    private fun pick(list: List<MediaController>?) {
        if (list.isNullOrEmpty()) {
            try {
                controller?.unregisterCallback(controllerCallback)
            } catch (ignored: Exception) {
            }
            controller = null
            onItem(null)
            return
        }
        val best = list.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: list.first()

        if (best.sessionToken != controller?.sessionToken) {
            try {
                controller?.unregisterCallback(controllerCallback)
            } catch (ignored: Exception) {
            }
            controller = best
            try {
                best.registerCallback(controllerCallback, handler)
            } catch (ignored: Exception) {
            }
        }
        emit()
    }

    private fun emit() {
        val c = controller
        if (c == null) {
            onItem(null)
            return
        }
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: c.packageName
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: ""
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val pos = c.playbackState?.position ?: 0L
        val dur = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val progress = if (dur > 0L) (pos.toFloat() / dur).coerceIn(0f, 1f) else -1f

        val key = "$title|$artist"
        if (key != artKey) {
            artKey = key
            val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            art = bmp?.let { Bitmap.createScaledBitmap(it, 160, 160, true) }
        }

        onItem(
            IslandItem(
                kind = IslandKind.MEDIA,
                title = title,
                subtitle = artist,
                progress = progress,
                art = art,
                playing = playing
            )
        )
    }
}
