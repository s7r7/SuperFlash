package com.superflash.app

/** طريقة تشغيل الفلاش: عبر نظام الكاميرا (عادي) أو مباشرة عبر الكيرنل (روت) */
interface FlashBackend {
    val maxLevel: Int
    fun on(level: Int): Boolean
    fun off(): Boolean
}
