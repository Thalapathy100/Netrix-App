package com.nikhil.netrix

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity

class FakeShutdownActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        )
        setContentView(R.layout.activity_fake_shutdown)

        val indicator = findViewById<LinearLayout>(R.id.shutdownIndicator)
        Handler(Looper.getMainLooper()).postDelayed({
            indicator.visibility = View.GONE
            val params = window.attributes
            params.screenBrightness = 0.01f
            window.attributes = params
        }, 3000)

        IntruderCameraHelper.captureAndDispatch(this, "Fake Power-Off Triggered on Locked Phone")
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return true
    }
}
