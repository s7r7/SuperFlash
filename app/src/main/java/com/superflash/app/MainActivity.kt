package com.superflash.app

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var torch: TorchController   // الوضع العادي
    private val root = RootTorch()                // وضع الروت
    private lateinit var backend: FlashBackend    // الوضع الحالي
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences

    private lateinit var txtInfo: TextView
    private lateinit var txtLevel: TextView
    private lateinit var txtSpeed: TextView
    private lateinit var txtRoot: TextView
    private lateinit var btnTorch: Button
    private lateinit var btnMax: Button
    private lateinit var btnStrobe: Button
    private lateinit var seekLevel: SeekBar
    private lateinit var seekSpeed: SeekBar
    private lateinit var swRoot: Switch
    private lateinit var chkAll: CheckBox

    private var level = 1
    private var torchOn = false
    private val rootMode get() = backend === root

    // ---------- الوميض ----------
    private var strobing = false
    private var strobeLightOn = false
    private var flashesPerSecond = 5

    private val strobeTick = object : Runnable {
        override fun run() {
            if (!strobing) return
            strobeLightOn = !strobeLightOn
            if (strobeLightOn) backend.on(level) else backend.off()
            val halfPeriodMs = (500L / flashesPerSecond).coerceAtLeast(20L)
            handler.postDelayed(this, halfPeriodMs)
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != torch.cameraId || strobing || rootMode) return
            torchOn = enabled
            refreshButtons()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        torch = TorchController(this)
        backend = torch
        prefs = getSharedPreferences(TorchController.PREFS, MODE_PRIVATE)
        if (torch.cameraId == null) Toast.makeText(this, R.string.no_flash, Toast.LENGTH_LONG).show()

        txtInfo = findViewById(R.id.txtInfo)
        txtLevel = findViewById(R.id.txtLevel)
        txtSpeed = findViewById(R.id.txtSpeed)
        txtRoot = findViewById(R.id.txtRoot)
        btnTorch = findViewById(R.id.btnTorch)
        btnMax = findViewById(R.id.btnMax)
        btnStrobe = findViewById(R.id.btnStrobe)
        seekLevel = findViewById(R.id.seekLevel)
        seekSpeed = findViewById(R.id.seekSpeed)
        swRoot = findViewById(R.id.swRoot)
        chkAll = findViewById(R.id.chkAll)

        // ---------- سلايدر السطوع ----------
        seekLevel.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                level = p + 1
                updateLevelText()
                if (torchOn && !strobing) backend.on(level)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) = saveLevel()
        })
        btnMax.setOnClickListener {
            seekLevel.progress = backend.maxLevel - 1
            saveLevel()
            if (!torchOn && !strobing) setTorch(true)
        }
        btnTorch.setOnClickListener { setTorch(!torchOn) }

        // ---------- سلايدر سرعة الوميض ----------
        seekSpeed.max = MAX_SPEED - 1
        seekSpeed.progress = flashesPerSecond - 1
        updateSpeedText()
        seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                flashesPerSecond = p + 1
                updateSpeedText()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        btnStrobe.setOnClickListener { if (strobing) stopStrobe() else startStrobe() }

        // ---------- وضع الروت ----------
        swRoot.setOnCheckedChangeListener { _, checked ->
            if (checked && !rootMode) askAndEnableRoot()
            else if (!checked && rootMode) switchBackend(torch)
        }
        chkAll.setOnCheckedChangeListener { _, checked ->
            root.useAllLeds = checked
            if (rootMode) {
                applyBackendRange()
                if (torchOn) backend.on(level)
            }
        }

        torch.registerCallback(torchCallback)
        applyBackendRange()
        refreshButtons()
    }

    // ================= وضع الروت =================

    private fun askAndEnableRoot() {
        AlertDialog.Builder(this)
            .setTitle(R.string.root_warn_title)
            .setMessage(R.string.root_warn_msg)
            .setPositiveButton(R.string.root_warn_ok) { _, _ -> enableRoot() }
            .setNegativeButton(R.string.cancel) { _, _ -> swRoot.isChecked = false }
            .setOnCancelListener { swRoot.isChecked = false }
            .show()
    }

    private fun enableRoot() {
        txtRoot.setText(R.string.root_checking)
        swRoot.isEnabled = false
        Thread {
            val granted = root.detect()
            runOnUiThread {
                swRoot.isEnabled = true
                when {
                    !granted -> {
                        txtRoot.setText(R.string.root_denied)
                        swRoot.isChecked = false
                    }
                    !root.usable -> {
                        txtRoot.text = getString(R.string.root_no_nodes, root.allNodesReport)
                        swRoot.isChecked = false
                    }
                    else -> {
                        chkAll.isEnabled = root.torchNodes.size > 1
                        txtRoot.text = getString(
                            R.string.root_ok,
                            root.torchNodes.joinToString { "${it.name} (max ${it.max})" },
                            root.switchNodes.joinToString { it.name }.ifEmpty { "-" },
                            root.allNodesReport
                        )
                        switchBackend(root)
                    }
                }
            }
        }.start()
    }

    private fun switchBackend(newBackend: FlashBackend) {
        val wasOn = torchOn
        if (strobing) stopStrobe()
        backend.off()
        torchOn = false
        backend = newBackend
        applyBackendRange()
        if (wasOn) setTorch(true)
        refreshButtons()
    }

    /** يضبط مدى سلايدر السطوع حسب الوضع الحالي */
    private fun applyBackendRange() {
        val max = backend.maxLevel
        val key = if (rootMode) TorchController.KEY_ROOT_LEVEL else TorchController.KEY_LEVEL
        level = prefs.getInt(key, max).coerceIn(1, max)
        seekLevel.max = max - 1
        seekLevel.progress = level - 1
        val adjustable = max > 1
        seekLevel.isEnabled = adjustable
        btnMax.isEnabled = adjustable
        updateLevelText()

        txtInfo.text = when {
            rootMode -> getString(R.string.info_root, max)
            torch.supportsLevels -> getString(R.string.info_levels, torch.defaultLevel, torch.maxLevel)
            else -> getString(R.string.info_no_levels)
        }
    }

    private fun saveLevel() {
        val key = if (rootMode) TorchController.KEY_ROOT_LEVEL else TorchController.KEY_LEVEL
        prefs.edit().putInt(key, level).apply()
    }

    // ================= التشغيل =================

    private fun setTorch(on: Boolean) {
        if (strobing) stopStrobe()
        val ok = if (on) backend.on(level) else backend.off()
        if (ok) torchOn = on
        else Toast.makeText(this, R.string.torch_busy, Toast.LENGTH_SHORT).show()
        refreshButtons()
    }

    private fun startStrobe() {
        if (!rootMode && torch.cameraId == null) return
        if (torchOn) backend.off()
        torchOn = false
        strobing = true
        strobeLightOn = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.post(strobeTick)
        refreshButtons()
    }

    private fun stopStrobe() {
        strobing = false
        handler.removeCallbacks(strobeTick)
        backend.off()
        strobeLightOn = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        refreshButtons()
    }

    private fun updateLevelText() {
        txtLevel.text = getString(
            if (rootMode) R.string.level_label_root else R.string.level_label,
            level, backend.maxLevel
        )
    }

    private fun updateSpeedText() {
        txtSpeed.text = getString(R.string.speed_label, flashesPerSecond)
    }

    private fun refreshButtons() {
        btnTorch.setText(if (torchOn) R.string.torch_off else R.string.torch_on)
        btnTorch.isActivated = torchOn
        btnStrobe.setText(if (strobing) R.string.strobe_stop else R.string.strobe_start)
        btnStrobe.isActivated = strobing
    }

    override fun onDestroy() {
        handler.removeCallbacks(strobeTick)
        torch.unregisterCallback(torchCallback)
        if (strobing || torchOn) backend.off()
        root.close()
        super.onDestroy()
    }

    companion object {
        /** أقصى سرعة وميض (ومضة/ثانية) */
        const val MAX_SPEED = 25
    }
}
