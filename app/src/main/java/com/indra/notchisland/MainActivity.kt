package com.indra.notchisland

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var tvOverlay: TextView
    private lateinit var tvNotif: TextView
    private lateinit var btnToggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        tvOverlay = findViewById(R.id.tvOverlay)
        tvNotif = findViewById(R.id.tvNotif)
        btnToggle = findViewById(R.id.btnToggle)

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (ignored: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                } catch (ignored2: Exception) {
                }
            }
        }

        findViewById<Button>(R.id.btnNotif).setOnClickListener {
            try {
                startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            } catch (ignored: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (ignored2: Exception) {
                }
            }
        }

        btnToggle.setOnClickListener { toggleService() }

        findViewById<Button>(R.id.btnStack).setOnClickListener {
            startIfNeeded()
            IslandService.send(this, IslandService.ACTION_TEST_STACK)
        }
        findViewById<Button>(R.id.btnMedia).setOnClickListener {
            startIfNeeded()
            IslandService.send(this, IslandService.ACTION_TEST_MEDIA)
        }
        findViewById<Button>(R.id.btnCharging).setOnClickListener {
            startIfNeeded()
            IslandService.send(this, IslandService.ACTION_TEST_CHARGING)
        }
        findViewById<Button>(R.id.btnTorch).setOnClickListener {
            startIfNeeded()
            IslandService.send(this, IslandService.ACTION_TEST_TORCH)
        }
        findViewById<Button>(R.id.btnStopwatch).setOnClickListener {
            startIfNeeded()
            IslandService.send(this, IslandService.ACTION_TEST_STOPWATCH)
        }

        setupShape()
        setupSliders()
        askNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        updateUi()
    }

    private fun setupShape() {
        val swFlush = findViewById<Switch>(R.id.swFlush)
        swFlush.isChecked = prefs.flushTop
        swFlush.setOnCheckedChangeListener { _, checked ->
            prefs.flushTop = checked
            IslandService.send(this, IslandService.ACTION_REFRESH)
        }

        val swLive = findViewById<Switch>(R.id.swLive)
        swLive.isChecked = prefs.showNotifications
        swLive.setOnCheckedChangeListener { _, checked ->
            prefs.showNotifications = checked
            IslandService.send(this, IslandService.ACTION_REFRESH)
        }
    }

    private fun setupSliders() {
        val tvWidth = findViewById<TextView>(R.id.tvWidth)
        val tvHeight = findViewById<TextView>(R.id.tvHeight)
        val tvRadius = findViewById<TextView>(R.id.tvRadius)
        val tvOffset = findViewById<TextView>(R.id.tvOffset)
        val tvExpanded = findViewById<TextView>(R.id.tvExpanded)

        val seekWidth = findViewById<SeekBar>(R.id.seekWidth)
        val seekHeight = findViewById<SeekBar>(R.id.seekHeight)
        val seekRadius = findViewById<SeekBar>(R.id.seekRadius)
        val seekOffset = findViewById<SeekBar>(R.id.seekOffset)
        val seekExpanded = findViewById<SeekBar>(R.id.seekExpanded)

        // width: 1.2x .. 3.8x of the physical notch width
        seekWidth.progress = ((prefs.widthScale - 1.2f) * 10f).toInt().coerceIn(0, 26)
        tvWidth.text = widthLabel(prefs.widthScale)
        seekWidth.setOnSeekBarChangeListener(object : SimpleSeek() {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val scale = 1.2f + progress / 10f
                prefs.widthScale = scale
                tvWidth.text = widthLabel(scale)
                if (fromUser) IslandService.send(this@MainActivity, IslandService.ACTION_REFRESH)
            }
        })

        seekHeight.progress = prefs.extraHeightDp.coerceIn(0, 30)
        tvHeight.text = "Depth below status bar: ${prefs.extraHeightDp}dp"
        seekHeight.setOnSeekBarChangeListener(object : SimpleSeek() {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.extraHeightDp = progress
                tvHeight.text = "Depth below status bar: ${progress}dp"
                if (fromUser) IslandService.send(this@MainActivity, IslandService.ACTION_REFRESH)
            }
        })

        seekRadius.progress = prefs.bottomRadiusDp.coerceIn(0, 34)
        tvRadius.text = "Bottom corner radius: ${prefs.bottomRadiusDp}dp"
        seekRadius.setOnSeekBarChangeListener(object : SimpleSeek() {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.bottomRadiusDp = progress
                tvRadius.text = "Bottom corner radius: ${progress}dp"
                if (fromUser) IslandService.send(this@MainActivity, IslandService.ACTION_REFRESH)
            }
        })

        seekOffset.progress = prefs.yOffsetDp.coerceIn(0, 48)
        tvOffset.text = "Push down: ${prefs.yOffsetDp}dp"
        seekOffset.setOnSeekBarChangeListener(object : SimpleSeek() {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.yOffsetDp = progress
                tvOffset.text = "Push down: ${progress}dp"
                if (fromUser) IslandService.send(this@MainActivity, IslandService.ACTION_REFRESH)
            }
        })

        seekExpanded.progress = (prefs.expandedWidthDp - 280).coerceIn(0, 160)
        tvExpanded.text = "Expanded card width: ${prefs.expandedWidthDp}dp"
        seekExpanded.setOnSeekBarChangeListener(object : SimpleSeek() {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val width = 280 + progress
                prefs.expandedWidthDp = width
                tvExpanded.text = "Expanded card width: ${width}dp"
                if (fromUser) IslandService.send(this@MainActivity, IslandService.ACTION_REFRESH)
            }
        })
    }

    private fun widthLabel(scale: Float): String =
        String.format(Locale.US, "Width vs notch: %.1f×", scale)

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            }
        }
    }

    private fun toggleService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant 'display over other apps' first", Toast.LENGTH_SHORT).show()
            return
        }
        if (prefs.enabled) {
            IslandService.stop(this)
            prefs.enabled = false
        } else {
            prefs.enabled = true
            IslandService.start(this)
            Toast.makeText(this, "Island on. Play something to see it.", Toast.LENGTH_SHORT).show()
        }
        updateUi()
    }

    private fun startIfNeeded() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant 'display over other apps' first", Toast.LENGTH_SHORT).show()
            return
        }
        if (!prefs.enabled) {
            prefs.enabled = true
            IslandService.start(this)
        }
        updateUi()
    }

    private fun updateUi() {
        val overlay = Settings.canDrawOverlays(this)
        tvOverlay.text = if (overlay) {
            "Display over other apps: granted"
        } else {
            "Display over other apps: not granted"
        }
        tvOverlay.setTextColor(if (overlay) 0xFF34C759.toInt() else 0xFFFF9F0A.toInt())

        val notif = IslandListenerService.hasAccess(this)
        tvNotif.text = if (notif) {
            "Notification access: granted"
        } else {
            "Notification access: not granted (music and live notifications will not show)"
        }
        tvNotif.setTextColor(if (notif) 0xFF34C759.toInt() else 0xFFFF9F0A.toInt())

        btnToggle.text = if (prefs.enabled) "Stop island" else "Start island"
    }

    private abstract class SimpleSeek : SeekBar.OnSeekBarChangeListener {
        override fun onStartTrackingTouch(bar: SeekBar?) {}
        override fun onStopTrackingTouch(bar: SeekBar?) {}
    }
}
