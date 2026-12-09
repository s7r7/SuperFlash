package com.superflash.app

/** طريقة تشغيل الفلاش: عبر نظام الكاميرا (عادي) أو مباشرة عبر الكيرنل (روت) */
interface FlashBackend {
    val maxLevel: Int
    fun on(level: Int): Boolean
    /** إطفاء نهائي (يعيد الفلاش لتحكم النظام) */
    fun off(): Boolean
    /** إطفاء مؤقت أثناء الوميض (أسرع، بدون إعادة التحكم للنظام) */
    fun pulseOff(): Boolean = off()
}
