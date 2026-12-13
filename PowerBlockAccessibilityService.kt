package com.nikhil.netrix

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class PowerBlockAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkgName = event?.packageName?.toString() ?: return
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        if (keyguard.isKeyguardLocked && pkgName == "com.android.systemui") {
            val text = event.text.toString().lowercase()
            if (text.contains("power off") || text.contains("restart") || text.contains("emergency")) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                val fakeIntent = Intent(this, FakeShutdownActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(fakeIntent)
            }
        }
    }

    override fun onInterrupt() {}
}
