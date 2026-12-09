package com.superflash.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** يعيد تشغيل "تقوية فلاش النظام" تلقائياً بعد إعادة تشغيل الهاتف */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // بعد الإقلاع الفلاش مطفأ دائماً
        context.getSharedPreferences(FlashEngine.PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("torch_on", false).apply()
        if (BoostService.isEnabled(context)) {
            BoostService.setEnabled(context, true)
        }
    }
}
