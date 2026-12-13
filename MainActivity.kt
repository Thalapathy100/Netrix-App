package com.nikhil.netrix

import android.Manifest
import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.app.admin.FactoryResetProtectionPolicy
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.security.SecureRandom

class MainActivity : AppCompatActivity() {

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = SecureVault.getPrefs(this)
        val etPhone = findViewById<EditText>(R.id.etEmergencyPhone)
        val etPin = findViewById<EditText>(R.id.etSecretPin)
        val etReceiverEmail = findViewById<EditText>(R.id.etReceiverEmail)
        val etSenderEmail = findViewById<EditText>(R.id.etSenderEmail)
        val etAppPass = findViewById<EditText>(R.id.etAppPassword)
        val etFirebaseUrl = findViewById<EditText>(R.id.etFirebaseUrl)
        val etDeviceId = findViewById<EditText>(R.id.etDeviceId)
        val etResetOtp = findViewById<EditText>(R.id.etResetOtp)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        etPhone.setText(prefs.getString("emergency_phone", ""))
        etPin.setText(prefs.getString("secret_pin", ""))
        etReceiverEmail.setText(prefs.getString("receiver_email", ""))
        etSenderEmail.setText(prefs.getString("sender_email", ""))
        etAppPass.setText(prefs.getString("app_password", ""))
        etFirebaseUrl.setText(prefs.getString("firebase_url", ""))
        etDeviceId.setText(prefs.getString("device_id", ""))

        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.CAMERA,
                Manifest.permission.SEND_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_PHONE_STATE
            ),
            101
        )

        findViewById<Button>(R.id.btnSaveConfig).setOnClickListener {
            val phone = etPhone.text.toString().trim()
            val pin = etPin.text.toString().trim()
            if (phone.isEmpty() || pin.length < 4) {
                Toast.makeText(this, "Enter alternative phone & 4+ digit PIN", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Record baseline SIM subscription IDs to detect future SIM swaps
            val subMgr = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val activeIds = try {
                subMgr.activeSubscriptionInfoList?.joinToString(",") { it.subscriptionId.toString() } ?: ""
            } catch (_: Exception) { "" }

            prefs.edit()
                .putString("emergency_phone", phone)
                .putString("secret_pin", pin)
                .putString("receiver_email", etReceiverEmail.text.toString().trim())
                .putString("sender_email", etSenderEmail.text.toString().trim())
                .putString("app_password", etAppPass.text.toString().trim())
                .putString("firebase_url", etFirebaseUrl.text.toString().trim().removeSuffix("/"))
                .putString("device_id", etDeviceId.text.toString().trim())
                .putString("baseline_sim_ids", activeIds)
                .putBoolean("shield_active", true)
                .apply()

            val serviceIntent = Intent(this, TrackerForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            tvStatus.text = "Status: NETRIX SHIELD ENCRYPTED & ACTIVE"
            tvStatus.setTextColor(0xFF4ADE80.toInt())
            Toast.makeText(this, "Netrix Shield Activated!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnEnableAdmin).setOnClickListener {
            val compName = ComponentName(this, SecurityDeviceAdminReceiver::class.java)
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, compName)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Protects Netrix from unauthorized removal.")
            }
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnEnforceResetLock).setOnClickListener {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val admin = ComponentName(this, SecurityDeviceAdminReceiver::class.java)
            if (dpm.isDeviceOwnerApp(packageName)) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
                dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val ownerEmail = prefs.getString("receiver_email", "") ?: ""
                    if (ownerEmail.isNotEmpty()) {
                        val policy = FactoryResetProtectionPolicy.Builder()
                            .setFactoryResetProtectionAccounts(listOf(ownerEmail))
                            .setFactoryResetProtectionEnabled(true)
                            .build()
                        dpm.setFactoryResetProtectionPolicy(admin, policy)
                    }
                }
                Toast.makeText(this, "OS-Level Factory Reset LOCKED!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(
                    this,
                    "Set Device Owner via ADB first: dpm set-device-owner com.nikhil.netrix/.SecurityDeviceAdminReceiver",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        findViewById<Button>(R.id.btnRequestResetOtp).setOnClickListener {
            val otp = (100000 + SecureRandom().nextInt(900000)).toString()
            prefs.edit()
                .putString("pending_reset_otp", otp)
                .putLong("otp_expiry", System.currentTimeMillis() + 10 * 60 * 1000)
                .apply()

            AlertDispatcher.dispatchAlert(
                this,
                "FACTORY RESET OTP REQUEST: Your 6-digit verification code is $otp (Valid for 10 mins)",
                null
            )
            Toast.makeText(this, "6-Digit Reset OTP sent to your Gmail!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnVerifyResetOtp).setOnClickListener {
            val entered = etResetOtp.text.toString().trim()
            val savedOtp = prefs.getString("pending_reset_otp", "") ?: ""
            val expiry = prefs.getLong("otp_expiry", 0L)

            if (entered.isNotEmpty() && entered == savedOtp && System.currentTimeMillis() <= expiry) {
                val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
                val admin = ComponentName(this, SecurityDeviceAdminReceiver::class.java)
                if (dpm.isDeviceOwnerApp(packageName)) {
                    dpm.clearUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
                    dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
                }
                prefs.edit().remove("pending_reset_otp").apply()
                Toast.makeText(this, "OTP Verified! Factory Reset restriction lifted.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Invalid or Expired OTP!", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
