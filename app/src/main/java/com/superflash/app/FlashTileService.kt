package com.superflash.app

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * زر "سوبر فلاش" في مركز التحكم:
 *  - ضغطة: تشغيل/إطفاء بآخر سطوع (ويطفئ الوميض إن كان يعمل)
 *  - ضغطة مطوّلة: تفتح PanelActivity (سلايدر السطوع والوميض)
 * يستخدم وضع الروت تلقائياً إذا كان مفعّلاً في التطبيق.
 */
class FlashTileService : TileService() {

    private val listener: () -> Unit = { updateTile() }

    override fun onStartListening() {
        FlashEngine.init(this)
        FlashEngine.addListener(listener)
        updateTile()
    }

    override fun onStopListening() {
        FlashEngine.removeListener(listener)
    }

    override fun onClick() {
        FlashEngine.init(this)
        if (FlashEngine.torchOn || FlashEngine.strobing) FlashEngine.allOff()
        else FlashEngine.setTorch(true)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val e = FlashEngine
        tile.state = when {
            e.torch.cameraId == null && !e.rootMode -> Tile.STATE_UNAVAILABLE
            e.torchOn || e.strobing -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
