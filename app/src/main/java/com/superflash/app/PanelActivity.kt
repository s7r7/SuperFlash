package com.superflash.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button

/**
 * لوحة صغيرة تظهر عند الضغط المطوّل على زر "سوبر فلاش" في مركز التحكم:
 * سلايدر السطوع + الوميض + سلايدر السرعة.
 */
class PanelActivity : Activity() {

    private lateinit var controls: ControlsBinder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FlashEngine.init(this)
        setContentView(R.layout.activity_panel)
        val w = (resources.displayMetrics.widthPixels * 0.92).toInt()
        window.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)

        controls = ControlsBinder(this)
        findViewById<Button>(R.id.btnOpenApp).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    override fun onStart() { super.onStart(); controls.start() }
    override fun onStop() { controls.stop(); super.onStop() }
}
