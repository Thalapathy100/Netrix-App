package com.nikhil.netrix

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class SecurityDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onPasswordFailed(context: Context, intent: Intent) {
        AlertDispatcher.dispatchAlert(
            context,
            "Wrong Unlock PIN/Pattern Attempt Detected",
            null
        )
    }
}
