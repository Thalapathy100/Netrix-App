package com.nikhil.netrix

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsManager
import com.google.android.gms.location.LocationServices

class EmergencySmsReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = SecureVault.getPrefs(context)
        if (!prefs.getBoolean("shield_active", false)) return

        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val serviceIntent = Intent(context, TrackerForegroundService::class.java)
            context.startForegroundService(serviceIntent)
            AlertDispatcher.dispatchAlert(context, "Device Rebooted - Netrix Active", null)
            return
        }

        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val secretPin = prefs.getString("secret_pin", "") ?: return
            for (sms in Telephony.Sms.Intents.getMessagesFromIntent(intent)) {
                val body = sms.messageBody.trim()
                val sender = sms.originatingAddress ?: continue

                if (body.equals("TRACK#$secretPin", ignoreCase = true)) {
                    val fusedLocation = LocationServices.getFusedLocationProviderClient(context)
                    fusedLocation.lastLocation.addOnSuccessListener { loc ->
                        val msg = if (loc != null) {
                            "NETRIX LOCATION:\nhttps://maps.google.com/?q=${loc.latitude},${loc.longitude}"
                        } else {
                            "NETRIX ALERT: GPS fixing... Retry in 15 sec."
                        }
                        SmsManager.getDefault().sendTextMessage(sender, null, msg, null, null)
                        AlertDispatcher.dispatchAlert(context, "Offline SMS Location Requested by $sender", null)
                    }
                }
            }
        }
    }
}
