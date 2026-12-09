package com.superflash.app

import android.app.Activity
import android.Manifest
import android.app.AlertDialog
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var controls: ControlsBinder
    private lateinit var swRoot: Switch
    private lateinit var chkAll: CheckBox
    private lateinit var txtRoot: TextView
    private lateinit var btnRepair: Button
    private lateinit var swBoost: Switch
    private val e = FlashEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FlashEngine.init(this)
        setContentView(R.layout.activity_main)
        if (e.torch.cameraId == null) Toast.makeText(this, R.string.no_flash, Toast.LENGTH_LONG).show()

        controls = ControlsBinder(this)
        swRoot = findViewById(R.id.swRoot)
        chkAll = findViewById(R.id.chkAll)
        txtRoot = findViewById(R.id.txtRoot)
        btnRepair = findViewById(R.id.btnRepair)
        swBoost = findViewById(R.id.swBoost)
        swBoost.isChecked = BoostService.isEnabled(this)
        if (swBoost.isChecked) BoostService.setEnabled(this, true)
        swBoost.setOnCheckedChangeListener { _, checked ->
            if (!checked) BoostService.setEnabled(this, false)
            else if (e.root.usable) startBoost()
            else detectThen { if (e.root.usable) startBoost() else swBoost.isChecked = false }
        }

        swRoot.isChecked = e.rootMode
        chkAll.isChecked = e.root.useAllLeds
        chkAll.isEnabled = e.root.torchNodes.size > 1
        if (e.root.allNodesReport.isNotBlank()) showRootReport()

        swRoot.setOnCheckedChangeListener { _, checked ->
            if (checked && !e.rootMode) askAndEnableRoot()
            else if (!checked && e.rootRequested) {
                e.setRootEnabled(false)
                controls.refresh()
            }
        }
        chkAll.setOnCheckedChangeListener { _, checked ->
            e.root.useAllLeds = checked
            if (e.rootMode && e.torchOn) e.setTorch(true)
            controls.refresh()
        }
        btnRepair.setOnClickListener { repairSystemFlash() }
    }

    override fun onStart() { super.onStart(); controls.start() }
    override fun onStop() { controls.stop(); super.onStop() }

    // ================= وضع الروت =================

    private fun askAndEnableRoot() {
        AlertDialog.Builder(this)
            .setTitle(R.string.root_warn_title)
            .setMessage(R.string.root_warn_msg)
            .setPositiveButton(R.string.root_warn_ok) { _, _ -> detectThen { enableRoot() } }
            .setNegativeButton(R.string.cancel) { _, _ -> swRoot.isChecked = false }
            .setOnCancelListener { swRoot.isChecked = false }
            .show()
    }

    /** يفحص الليدات عبر الروت في الخلفية ثم ينفّذ next إذا نجح */
    private fun detectThen(next: () -> Unit) {
        txtRoot.setText(R.string.root_checking)
        swRoot.isEnabled = false
        btnRepair.isEnabled = false
        Thread {
            val granted = e.root.detect()
            runOnUiThread {
                swRoot.isEnabled = true
                btnRepair.isEnabled = true
                if (!granted) {
                    txtRoot.setText(R.string.root_denied)
                    swRoot.isChecked = e.rootMode
                } else {
                    showRootReport()
                    next()
                }
            }
        }.start()
    }

    private fun enableRoot() {
        if (!e.root.usable) {
            swRoot.isChecked = false
            return
        }
        chkAll.isEnabled = e.root.torchNodes.size > 1
        e.setRootEnabled(true)
        controls.refresh()
    }

    private fun repairSystemFlash() {
        detectThen {
            e.allOff()
            if (e.root.knownTriggers.isEmpty()) {
                Toast.makeText(this, R.string.repair_unknown, Toast.LENGTH_LONG).show()
            } else {
                e.root.repairSystemFlash()
                Toast.makeText(this, R.string.repair_done, Toast.LENGTH_LONG).show()
                // نعيد الفحص لنعرض الحالة بعد الإصلاح
                txtRoot.postDelayed({ detectThen { } }, 700)
            }
        }
    }

    private fun startBoost() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        BoostService.setEnabled(this, true)
        Toast.makeText(this, R.string.boost_on_toast, Toast.LENGTH_LONG).show()
    }

    private fun showRootReport() {
        val r = e.root
        txtRoot.text = if (!r.usable) {
            getString(R.string.root_no_nodes, r.allNodesReport)
        } else {
            getString(
                R.string.root_ok,
                r.torchNodes.joinToString { "${it.name} (max ${it.max})" },
                r.switchNodes.joinToString { it.name }.ifEmpty { "-" },
                r.knownTriggers.entries.joinToString("\n") { "${it.key} → ${it.value}" }.ifEmpty { "-" },
                r.allNodesReport
            )
        }
    }

    override fun onDestroy() {
        // لا نطفئ الفلاش هنا: يبقى يعمل ويمكن إطفاؤه من زر مركز التحكم
        super.onDestroy()
    }
}
