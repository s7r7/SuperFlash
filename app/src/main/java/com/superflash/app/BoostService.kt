package com.superflash.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * "تقوية فلاش النظام": خدمة تعمل في الخلفية وتراقب الفلاش.
 * عندما يشغّله النظام بأي طريقة (اختصار زر الصوت، مركز التحكم، شاشة القفل)
 * ترفعه فوراً لأقصى تيار عبر الروت (الليدين 500mA).
 * وعندما يطفئه النظام تطفئ الليد الثاني وتعيد الـ triggers.
 */
class BoostService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var boosted = false

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val e = FlashEngine
            if (cameraId != e.torch.cameraId) return
            // نتجاهل الفلاش الذي شغّله تطبيقنا نفسه عبر النظام
            // (في وضع الروت تطبيقنا لا يمر عبر النظام أصلاً)
            if (!e.rootMode && (e.torchOn || e.strobing)) return
            handler.removeCallbacksAndMessages(null)
            if (enabled) {
                // ننتظر قليلاً حتى يكمل النظام تشغيله ثم نرفع التيار
                handler.postDelayed({
                    if (e.root.usable) {
                        e.root.boostSystemTorch()
                        boosted = true
                    }
                }, 120)
            } else if (boosted) {
                boosted = false
                e.root.off()   // يطفئ الليد الثاني ويعيد ربط الفلاش بالنظام
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        FlashEngine.init(this)
        startAsForeground()
        FlashEngine.torch.registerCallback(callback)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        FlashEngine.torch.unregisterCallback(callback)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.boost_channel), NotificationManager.IMPORTANCE_MIN)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        val n = builder
            .setSmallIcon(R.drawable.ic_flash)
            .setContentTitle(getString(R.string.boost_notif_title))
            .setContentText(getString(R.string.boost_notif_text))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    companion object {
        private const val CHANNEL = "boost"
        private const val NOTIF_ID = 7
        const val KEY_BOOST = "boost_system"

        fun isEnabled(ctx: Context) =
            ctx.getSharedPreferences(FlashEngine.PREFS, Context.MODE_PRIVATE).getBoolean(KEY_BOOST, false)

        fun setEnabled(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences(FlashEngine.PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_BOOST, on).apply()
            val i = Intent(ctx, BoostService::class.java)
            if (on) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
                else ctx.startService(i)
            } else {
                ctx.stopService(i)
            }
        }
    }
}
