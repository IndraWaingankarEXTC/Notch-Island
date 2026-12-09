package com.indra.notchisland.watchers

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** A stopwatch that lives in the capsule. Started from the app or the expanded card. */
class StopwatchWatcher(
    private val onUpdate: (elapsedMs: Long, running: Boolean, active: Boolean) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var startedAt = 0L
    private var accumulated = 0L
    private var running = false
    private var active = false

    private val ticker = object : Runnable {
        override fun run() {
            onUpdate(elapsed(), running, active)
            if (active) handler.postDelayed(this, 200L)
        }
    }

    fun toggle() {
        if (!active) {
            active = true
            running = true
            accumulated = 0L
            startedAt = SystemClock.elapsedRealtime()
        } else if (running) {
            accumulated += SystemClock.elapsedRealtime() - startedAt
            running = false
        } else {
            startedAt = SystemClock.elapsedRealtime()
            running = true
        }
        emit()
    }

    fun reset() {
        active = false
        running = false
        accumulated = 0L
        handler.removeCallbacks(ticker)
        onUpdate(0L, false, false)
    }

    fun stop() {
        handler.removeCallbacks(ticker)
    }

    private fun emit() {
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun elapsed(): Long =
        accumulated + if (running) SystemClock.elapsedRealtime() - startedAt else 0L
}
