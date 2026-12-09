package com.superflash.app

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build

/**
 * يتحكم في الفلاش الخلفي.
 * على أندرويد 13+ (جهازك أندرويد 15) يستخدم turnOnTorchWithStrengthLevel
 * للتحكم بالسطوع من 1 حتى أقصى مستوى يسمح به العتاد (maxLevel).
 * النظام عادةً يشغّل الفلاش على المستوى الافتراضي (defaultLevel)،
 * وهو غالباً أقل من الأقصى، لذلك التطبيق يعطيك سطوعاً أعلى من فلاش النظام.
 */
class TorchController(context: Context) : FlashBackend {

    private val cm = context.getSystemService(CameraManager::class.java)

    val cameraId: String? = try {
        cm.cameraIdList.firstOrNull { id ->
            val c = cm.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (e: Exception) {
        null
    }

    /** أقصى مستوى سطوع يدعمه العتاد (1 = لا يدعم التدرج) */
    override val maxLevel: Int
    /** المستوى الذي يستخدمه فلاش النظام */
    val defaultLevel: Int

    init {
        var max = 1
        var def = 1
        if (cameraId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val c = cm.getCameraCharacteristics(cameraId)
                max = c.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                def = c.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1
            } catch (_: Exception) { }
        }
        maxLevel = max.coerceAtLeast(1)
        defaultLevel = def.coerceIn(1, maxLevel)
    }

    val supportsLevels: Boolean get() = maxLevel > 1

    /** تشغيل الفلاش بمستوى معيّن. يرجع false إذا فشل (مثلاً الكاميرا مستخدمة) */
    override fun on(level: Int): Boolean {
        val id = cameraId ?: return false
        return try {
            if (supportsLevels && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                cm.turnOnTorchWithStrengthLevel(id, level.coerceIn(1, maxLevel))
            } else {
                cm.setTorchMode(id, true)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun off(): Boolean {
        val id = cameraId ?: return false
        return try {
            cm.setTorchMode(id, false)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun registerCallback(cb: CameraManager.TorchCallback) =
        cm.registerTorchCallback(cb, null)

    fun unregisterCallback(cb: CameraManager.TorchCallback) =
        cm.unregisterTorchCallback(cb)

    companion object {
        const val KEY_ROOT_LEVEL = "root_level"
        const val PREFS = "superflash"
        const val KEY_LEVEL = "level"
    }
}
