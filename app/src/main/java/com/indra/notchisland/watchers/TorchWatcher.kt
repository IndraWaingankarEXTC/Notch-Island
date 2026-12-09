package com.indra.notchisland.watchers

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/**
 * Reports torch state. registerTorchCallback needs no CAMERA permission, which is
 * why we never ask for one.
 */
class TorchWatcher(
    private val context: Context,
    private val onChanged: (Boolean) -> Unit
) {
    private val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val handler = Handler(Looper.getMainLooper())
    private val states = HashMap<String, Boolean>()
    private var ids: List<String> = emptyList()
    private var registered = false

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            states[cameraId] = enabled
            onChanged(states.values.any { it })
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            states[cameraId] = false
            onChanged(states.values.any { it })
        }
    }

    fun start() {
        if (registered) return
        try {
            ids = cm.cameraIdList.toList()
            cm.registerTorchCallback(callback, handler)
            registered = true
        } catch (ignored: Exception) {
        }
    }

    fun stop() {
        if (!registered) return
        try {
            cm.unregisterTorchCallback(callback)
        } catch (ignored: Exception) {
        }
        registered = false
    }

    fun turnOff() {
        ids.forEach { id ->
            try {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
                if (hasFlash) cm.setTorchMode(id, false)
            } catch (ignored: Exception) {
            }
        }
    }
}
