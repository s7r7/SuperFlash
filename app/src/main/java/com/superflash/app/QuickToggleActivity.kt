package com.superflash.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.widget.Toast

/**
 * اختصار "⚡ فلاش كامل": يشغّل/يطفئ الفلاش بأقصى قوة ثم يُغلق فوراً بدون واجهة.
 * يُستخدم مع "اضغط مرتين على زر خفض الصوت" ← فتح تطبيق معيّن.
 * يستخدم وضع الروت (الليدين 500mA) إذا كان مفعّلاً في التطبيق.
 */
class QuickToggleActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // يعمل فوق شاشة القفل بدون إشعال الشاشة
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) setShowWhenLocked(true)

        FlashEngine.init(this)
        if (!FlashEngine.toggleFullPower()) {
            Toast.makeText(this, R.string.torch_busy, Toast.LENGTH_SHORT).show()
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
