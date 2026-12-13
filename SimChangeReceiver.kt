package com.nikhil.netrix

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.google.android.gms.location.LocationServices

class SimChangeReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.intent.action.SIM_STATE_CHANGED") return
        val state = intent.getStringExtra("ss") ?: return
        if (state != "LOADED") return

        val prefs = SecureVault.getPrefs(context)
        if (!prefs.getBoolean("shield_active", false)) return

        val altPhone = prefs.getString("emergency_phone", "") ?: return
        if (altPhone.isEmpty()) return

        val baseline = prefs.getString("baseline_sim_ids", "") ?: ""
        val subMgr = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
        val telMgr = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

        val currentSubs = try { subMgr.activeSubscriptionInfoList ?: emptyList() } catch (_: Exception) { emptyList() }
        val currentIds = currentSubs.joinToString(",") { it.subscriptionId.toString() }

        if (currentIds.isNotEmpty() && currentIds != baseline) {
            val carrier = telMgr.networkOperatorName ?: "Unknown Carrier"
            val fusedLocation = LocationServices.getFusedLocationProviderClient(context)
            fusedLocation.lastLocation.addOnSuccessListener { loc ->
                val mapLink = if (loc != null) "https://maps.google.com/?q=${loc.latitude},${loc.longitude}" else "GPS Fixing"
                val smsBody = "NETRIX SIM SWAP ALERT! New SIM detected ($carrier). Location: $mapLink"
                try {
                    SmsManager.getDefault().sendTextMessage(altPhone, null, smsBody, null, null)
                } catch (_: Exception) {}
                AlertDispatcher.dispatchAlert(context, "UNAUTHORIZED SIM INSERTED ($carrier) - SMS sent to $altPhone", null)
            }
        }
    }
}
