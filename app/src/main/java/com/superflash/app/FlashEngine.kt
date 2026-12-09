package com.superflash.app

import android.content.Context
import android.content.SharedPreferences
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/**
 * المحرك المشترك: التطبيق، زر مركز التحكم، ولوحة السلايدر (الضغط الطويل)
 * كلها تتحكم بنفس الحالة من هنا.
 */
object FlashEngine {

    const val MAX_SPEED = 25
    const val PREFS = "superflash"
    private const val KEY_LEVEL = "level"
    private const val KEY_ROOT_LEVEL = "root_level"
    private const val KEY_ROOT = "root_enabled"
    private const val KEY_SPEED = "speed"
    private const val KEY_ON = "torch_on"

    lateinit var torch: TorchController; private set
    lateinit var root: RootTorch; private set
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var ready = false

    val rootMode: Boolean get() = ready && prefs.getBoolean(KEY_ROOT, false) && root.usable
    val backend: FlashBackend get() = if (rootMode) root else torch

    /** نحفظ الحالة حتى يعرف الاختصار إن كان الفلاش شغّالاً حتى لو أُغلق التطبيق */
    var torchOn = false
        private set(v) {
            field = v
            if (ready) prefs.edit().putBoolean(KEY_ON, v).apply()
        }
    var strobing = false; private set
    private var strobeLightOn = false

    // ---------- مستمعين لتحديث الواجهات ----------
    private val listeners = mutableSetOf<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }
    private fun notifyChanged() = listeners.toList().forEach { it() }

    fun init(context: Context) {
        if (ready) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        torch = TorchController(app)
        root = RootTorch(prefs)
        ready = true
        torchOn = prefs.getBoolean(KEY_ON, false)
        // مزامنة إذا شُغّل/أُطفئ الفلاش من النظام
        torch.registerCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId != torch.cameraId || strobing || rootMode) return
                if (torchOn != enabled) {
                    torchOn = enabled
                    notifyChanged()
                }
            }
        })
    }

    // ---------- السطوع ----------
    val maxLevel: Int get() = backend.maxLevel

    var level: Int
        get() = prefs.getInt(if (rootMode) KEY_ROOT_LEVEL else KEY_LEVEL, maxLevel).coerceIn(1, maxLevel)
        set(v) {
            prefs.edit().putInt(if (rootMode) KEY_ROOT_LEVEL else KEY_LEVEL, v.coerceIn(1, maxLevel)).apply()
            if (torchOn && !strobing) backend.on(level)
            notifyChanged()
        }

    // ---------- السرعة ----------
    var speed: Int
        get() = prefs.getInt(KEY_SPEED, 5).coerceIn(1, MAX_SPEED)
        set(v) {
            prefs.edit().putInt(KEY_SPEED, v.coerceIn(1, MAX_SPEED)).apply()
            notifyChanged()
        }

    // ---------- التشغيل ----------
    fun setTorch(on: Boolean): Boolean {
        if (strobing) stopStrobeInternal()
        val ok = if (on) backend.on(level) else backend.off()
        if (ok) torchOn = on
        notifyChanged()
        return ok
    }

    fun toggleTorch() = setTorch(!(torchOn || strobing))

    /** للاختصار: تبديل الفلاش بأقصى قوة دون تغيير السطوع المحفوظ في السلايدر */
    fun toggleFullPower(): Boolean {
        if (torchOn || strobing) {
            allOff()
            return true
        }
        val ok = backend.on(maxLevel)
        if (ok) torchOn = true
        notifyChanged()
        return ok
    }

    fun allOff() {
        if (strobing) stopStrobeInternal()
        if (torchOn) backend.off()
        torchOn = false
        notifyChanged()
    }

    private val strobeTick = object : Runnable {
        override fun run() {
            if (!strobing) return
            strobeLightOn = !strobeLightOn
            if (strobeLightOn) backend.on(level) else backend.pulseOff()
            handler.postDelayed(this, (500L / speed).coerceAtLeast(20L))
        }
    }

    fun startStrobe() {
        if (strobing) return
        if (torchOn) backend.pulseOff()
        torchOn = false
        strobing = true
        strobeLightOn = false
        handler.post(strobeTick)
        notifyChanged()
    }

    private fun stopStrobeInternal() {
        strobing = false
        handler.removeCallbacks(strobeTick)
        backend.off()   // إطفاء نهائي يعيد التحكم للنظام
        strobeLightOn = false
    }

    fun stopStrobe() {
        if (!strobing) return
        stopStrobeInternal()
        notifyChanged()
    }

    fun toggleStrobe() = if (strobing) stopStrobe() else startStrobe()

    // ---------- الروت ----------
    fun setRootEnabled(enabled: Boolean) {
        val wasOn = torchOn
        allOff()
        prefs.edit().putBoolean(KEY_ROOT, enabled).apply()
        if (wasOn) setTorch(true)
        notifyChanged()
    }

    val rootRequested: Boolean get() = prefs.getBoolean(KEY_ROOT, false)
}
