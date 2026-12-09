package com.superflash.app

import android.hardware.camera2.CameraManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * زر "سوبر فلاش" في لوحة الإعدادات السريعة:
 * يشغّل الفلاش بآخر سطوع اخترته في التطبيق (افتراضياً الأقصى).
 */
class FlashTileService : TileService() {

    private var torch: TorchController? = null
    private var isOn = false

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != torch?.cameraId) return
            isOn = enabled
            updateTile()
        }
    }

    override fun onStartListening() {
        val t = TorchController(this)
        torch = t
        t.registerCallback(callback)
        updateTile()
    }

    override fun onStopListening() {
        torch?.unregisterCallback(callback)
    }

    override fun onClick() {
        val t = torch ?: TorchController(this).also { torch = it }
        if (isOn) {
            if (t.off()) isOn = false
        } else {
            val level = getSharedPreferences(TorchController.PREFS, MODE_PRIVATE)
                .getInt(TorchController.KEY_LEVEL, t.maxLevel)
            if (t.on(level)) isOn = true
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        tile.state = when {
            torch?.cameraId == null -> Tile.STATE_UNAVAILABLE
            isOn -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
