package com.indra.notchisland

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import com.indra.notchisland.watchers.BatteryWatcher
import com.indra.notchisland.watchers.MediaWatcher
import com.indra.notchisland.watchers.NotificationWatcher
import com.indra.notchisland.watchers.StopwatchWatcher
import com.indra.notchisland.watchers.TorchWatcher
import java.util.LinkedHashMap
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Owns the overlay window and the live item registry. The window is kept exactly
 * as big as the island is right now, so it never eats touches it should not.
 */
class IslandService : Service(), IslandView.Callback {

    companion object {
        const val ACTION_TEST_MEDIA = "com.indra.notchisland.TEST_MEDIA"
        const val ACTION_TEST_CHARGING = "com.indra.notchisland.TEST_CHARGING"
        const val ACTION_TEST_TORCH = "com.indra.notchisland.TEST_TORCH"
        const val ACTION_TEST_STOPWATCH = "com.indra.notchisland.TEST_STOPWATCH"
        const val ACTION_TEST_STACK = "com.indra.notchisland.TEST_STACK"
        const val ACTION_REFRESH = "com.indra.notchisland.REFRESH"

        private const val CHANNEL_ID = "notch_island"
        private const val NOTIFICATION_ID = 4711

        fun start(context: Context) {
            val intent = Intent(context, IslandService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, IslandService::class.java))
        }

        fun send(context: Context, action: String) {
            val intent = Intent(context, IslandService::class.java).setAction(action)
            try {
                context.startService(intent)
            } catch (ignored: Exception) {
            }
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs

    private var view: IslandView? = null
    private var params: WindowManager.LayoutParams? = null

    private val items = LinkedHashMap<IslandKind, IslandItem>()
    private var index = 0

    private var battery: BatteryWatcher? = null
    private var torch: TorchWatcher? = null
    private var media: MediaWatcher? = null
    private var stopwatch: StopwatchWatcher? = null
    private var notifications: NotificationWatcher? = null

    private var notchCenterX = 0
    private var screenW = 0
    private var cameraHalf = 0f
    private var appliedTheme = -1
    private var yOffsetPx = 0
    private var cW = 0
    private var cH = 0
    private var eW = 0
    private var eH = 0

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureWatchers()

        when (intent?.action) {
            ACTION_TEST_MEDIA -> testMedia()
            ACTION_TEST_CHARGING -> testCharging()
            ACTION_TEST_TORCH -> testTorch()
            ACTION_TEST_STOPWATCH -> stopwatch?.toggle()
            ACTION_TEST_STACK -> testStack()
            ACTION_REFRESH -> {
                media?.start()
                notifications?.refresh()
                refresh()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        battery?.stop()
        torch?.stop()
        media?.stop()
        stopwatch?.stop()
        notifications?.stop()
        removeWindow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refresh()
    }

    // ------------------------------------------------------------- watchers

    private fun ensureWatchers() {
        if (battery == null) {
            battery = BatteryWatcher(this) { percent, charging ->
                if (charging) {
                    items[IslandKind.CHARGING] = IslandItem(
                        kind = IslandKind.CHARGING,
                        title = "Charging",
                        subtitle = "$percent% · plugged in",
                        progress = percent / 100f,
                        accent = when {
                            percent >= 80 -> 0xFF34C759.toInt()
                            percent >= 30 -> 0xFF0A84FF.toInt()
                            else -> 0xFFFF9F0A.toInt()
                        }
                    )
                } else {
                    items.remove(IslandKind.CHARGING)
                }
                refresh()
            }.also { it.start() }
        }

        if (torch == null) {
            torch = TorchWatcher(this) { on ->
                if (on) {
                    items[IslandKind.TORCH] = IslandItem(
                        kind = IslandKind.TORCH,
                        title = "Flashlight",
                        subtitle = "Tap to turn it off",
                        accent = 0xFFFFD60A.toInt()
                    )
                } else {
                    items.remove(IslandKind.TORCH)
                }
                refresh()
            }.also { it.start() }
        }

        if (media == null) {
            media = MediaWatcher(this) { item ->
                if (item == null) {
                    items.remove(IslandKind.MEDIA)
                } else {
                    items[IslandKind.MEDIA] = item
                }
                refresh()
            }.also { it.start() }
        }

        if (notifications == null) {
            notifications = NotificationWatcher(this) { item ->
                if (item == null) {
                    items.remove(IslandKind.NOTIFICATION)
                } else {
                    items[IslandKind.NOTIFICATION] = item
                }
                refresh()
            }.also { it.start() }
        }

        if (stopwatch == null) {
            stopwatch = StopwatchWatcher { elapsed, running, active ->
                if (!active) {
                    items.remove(IslandKind.STOPWATCH)
                } else {
                    items[IslandKind.STOPWATCH] = IslandItem(
                        kind = IslandKind.STOPWATCH,
                        title = formatTime(elapsed),
                        subtitle = if (running) "Running" else "Paused",
                        playing = running
                    )
                }
                refresh()
            }
        }
    }

    // ------------------------------------------------------------- geometry

    private fun computeGeometry(count: Int) {
        val m = NotchGeometry.read(this)
        screenW = m.screenWidth
        val cut = m.cutout
        val notchWidth = cut?.width()?.toFloat() ?: (m.screenWidth * 0.085f)
        notchCenterX = cut?.let { (it.left + it.right) / 2 } ?: (m.screenWidth / 2)
        cameraHalf = notchWidth / 2f

        // Hard ceiling: the island must never reach the clock or the battery/signal
        // cluster, so it is capped at 46% of the screen and stays inside that band.
        cW = max(notchWidth * prefs.widthScale, dp(150f).toFloat())
            .toInt()
            .coerceAtMost((m.screenWidth * 0.46f).toInt())

        val notchBottom = cut?.bottom ?: 0
        cH = max(m.statusBarHeight, notchBottom) + dp(prefs.extraHeightDp.toFloat())

        eW = min(dp(prefs.expandedWidthDp.toFloat()), m.screenWidth - dp(20f))
        eH = if (count <= 1) {
            dp(132f)
        } else {
            dp(8f) + dp(56f) * min(count, 3) + dp(6f) * (min(count, 3) - 1)
        }
        yOffsetPx = dp(prefs.yOffsetDp.toFloat())
    }

    // ---------------------------------------------------------------- window

    private fun refresh() {
        val list = items.values.toList()
        if (list.isEmpty()) {
            removeWindow()
            return
        }
        if (index >= list.size) index = 0
        computeGeometry(list.size)
        showWindow()
        view?.items = list
        view?.index = index
    }

    private fun showWindow() {
        if (params != null && appliedTheme != prefs.theme) {
            removeWindow()
        }
        appliedTheme = prefs.theme

        val v = view ?: IslandView(this).also {
            it.callback = this
            view = it
        }
        v.collapsedWidth = cW
        v.collapsedHeight = cH
        v.expandedWidth = eW
        v.expandedHeight = eH
        v.cameraHalfWidth = cameraHalf
        v.curve = prefs.bottomRadiusDp / 34f
        v.applyTheme(prefs.theme)
        v.flushTop = prefs.flushTop
        v.bottomRadius = prefs.bottomRadiusDp * resources.displayMetrics.density

        if (params == null) {
            val p = WindowManager.LayoutParams(
                cW,
                cH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            )
            p.gravity = Gravity.TOP or Gravity.LEFT
            p.x = (notchCenterX - cW / 2).coerceIn(0, (screenW - cW).coerceAtLeast(0))
            p.y = yOffsetPx
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                prefs.theme == IslandView.THEME_GLASS
            ) {
                try {
                    p.flags = p.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    p.setBackgroundBlurRadius(dp(24))
                } catch (ignored: Throwable) {
                }
            }
            params = p
            try {
                wm.addView(v, p)
            } catch (ignored: Exception) {
                params = null
                view = null
                return
            }
        } else {
            onLayoutSizeChanged()
        }
    }

    private fun removeWindow() {
        val v = view ?: return
        view = null
        params = null
        try {
            wm.removeViewImmediate(v)
        } catch (ignored: Exception) {
        }
    }

    override fun onLayoutSizeChanged() {
        val v = view ?: return
        val p = params ?: return
        val f = v.fraction
        p.width = (v.collapsedWidth + (v.expandedWidth - v.collapsedWidth) * f).toInt()
        p.height = (v.collapsedHeight + (v.expandedHeight - v.collapsedHeight) * f).toInt()
        p.x = (notchCenterX - p.width / 2).coerceIn(0, (screenW - p.width).coerceAtLeast(0))
        p.y = yOffsetPx
        try {
            wm.updateViewLayout(v, p)
        } catch (ignored: Exception) {
        }
    }

    override fun onCycle(delta: Int) {
        val n = items.size
        if (n <= 1) return
        index = ((index + delta) % n + n) % n
        view?.index = index
    }

    override fun onAction(action: IslandAction) {
        when (action) {
            IslandAction.TogglePlayback -> media?.toggle()
            IslandAction.PrevTrack -> media?.previous()
            IslandAction.NextTrack -> media?.next()
            IslandAction.TurnTorchOff -> torch?.turnOff()
            IslandAction.ToggleStopwatch -> stopwatch?.toggle()
            IslandAction.ResetStopwatch -> stopwatch?.reset()
            IslandAction.Collapse -> view?.collapse()
        }
    }

    // ----------------------------------------------------------------- tests

    private fun testMedia() {
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF4C3AA8.toInt())
        items[IslandKind.MEDIA] = IslandItem(
            kind = IslandKind.MEDIA,
            title = "Test track",
            subtitle = "Notch Island",
            progress = 0.42f,
            art = bmp,
            playing = true
        )
        refresh()
    }

    private fun testCharging() {
        items[IslandKind.CHARGING] = IslandItem(
            kind = IslandKind.CHARGING,
            title = "Charging",
            subtitle = "64% · plugged in",
            progress = 0.64f,
            accent = 0xFF34C759.toInt()
        )
        refresh()
    }

    private fun testTorch() {
        items[IslandKind.TORCH] = IslandItem(
            kind = IslandKind.TORCH,
            title = "Flashlight",
            subtitle = "Tap to turn it off",
            accent = 0xFFFFD60A.toInt()
        )
        refresh()
    }

    /** Fills the island with four items so you can see the stacked card. */
    private fun testStack() {
        testMedia()
        testCharging()
        testTorch()
        items[IslandKind.NOTIFICATION] = IslandItem(
            kind = IslandKind.NOTIFICATION,
            title = "Navigating to Home",
            subtitle = "12 min · 4.2 km",
            progress = 0.35f,
            accent = 0xFF0A84FF.toInt()
        )
        refresh()
    }

    // ---------------------------------------------------------- notification

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Capsule service",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Keeps the notch capsule running"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val intent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Notch Island is running")
            .setContentText("The island appears when something is active")
            .setSmallIcon(R.drawable.ic_island)
            .setContentIntent(intent)
            .setOngoing(true)
            .build()
    }

    private fun formatTime(ms: Long): String {
        val total = ms / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }
}
