package com.superflash.app

import android.app.Activity
import android.view.WindowManager
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * يربط عناصر التحكم المشتركة (layout/controls.xml) بالمحرك.
 * يُستخدم في الشاشة الرئيسية وفي لوحة الضغط الطويل.
 */
class ControlsBinder(private val a: Activity) {

    private val txtInfo: TextView = a.findViewById(R.id.txtInfo)
    private val txtLevel: TextView = a.findViewById(R.id.txtLevel)
    private val txtSpeed: TextView = a.findViewById(R.id.txtSpeed)
    private val btnTorch: Button = a.findViewById(R.id.btnTorch)
    private val btnMax: Button = a.findViewById(R.id.btnMax)
    private val btnStrobe: Button = a.findViewById(R.id.btnStrobe)
    private val seekLevel: SeekBar = a.findViewById(R.id.seekLevel)
    private val seekSpeed: SeekBar = a.findViewById(R.id.seekSpeed)

    private val e = FlashEngine
    private val listener: () -> Unit = { a.runOnUiThread { refresh() } }

    init {
        seekLevel.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) e.level = p + 1
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        btnMax.setOnClickListener {
            e.level = e.maxLevel
            if (!e.torchOn && !e.strobing) turnOn()
        }
        btnTorch.setOnClickListener { if (e.torchOn) e.setTorch(false) else turnOn() }

        seekSpeed.max = FlashEngine.MAX_SPEED - 1
        seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) e.speed = p + 1
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        btnStrobe.setOnClickListener { e.toggleStrobe() }
    }

    private fun turnOn() {
        if (!e.setTorch(true)) Toast.makeText(a, R.string.torch_busy, Toast.LENGTH_SHORT).show()
    }

    fun start() { e.addListener(listener); refresh() }
    fun stop() { e.removeListener(listener) }

    fun refresh() {
        val max = e.maxLevel
        seekLevel.max = max - 1
        seekLevel.progress = e.level - 1
        seekLevel.isEnabled = max > 1
        btnMax.isEnabled = max > 1
        txtLevel.text = a.getString(
            if (e.rootMode) R.string.level_label_root else R.string.level_label, e.level, max
        )
        seekSpeed.progress = e.speed - 1
        txtSpeed.text = a.getString(R.string.speed_label, e.speed)

        txtInfo.text = when {
            e.rootMode -> a.getString(R.string.info_root, max)
            e.torch.supportsLevels -> a.getString(R.string.info_levels, e.torch.defaultLevel, e.torch.maxLevel)
            else -> a.getString(R.string.info_no_levels)
        }

        btnTorch.setText(if (e.torchOn) R.string.torch_off else R.string.torch_on)
        btnTorch.isActivated = e.torchOn
        btnStrobe.setText(if (e.strobing) R.string.strobe_stop else R.string.strobe_start)
        btnStrobe.isActivated = e.strobing

        if (e.strobing) a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
