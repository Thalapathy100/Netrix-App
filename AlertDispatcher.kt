package com.nikhil.netrix

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.telephony.TelephonyManager
import android.util.Base64
import com.google.android.gms.location.LocationServices
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import javax.activation.DataHandler
import javax.activation.FileDataSource
import javax.mail.*
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart

object AlertDispatcher {

    @SuppressLint("MissingPermission")
    fun dispatchAlert(context: Context, title: String, photoFile: File?) {
        val fusedLocation = LocationServices.getFusedLocationProviderClient(context)
        fusedLocation.lastLocation.addOnSuccessListener { loc ->
            val lat = loc?.latitude ?: 0.0
            val lng = loc?.longitude ?: 0.0
            val mapLink = if (loc != null) "https://maps.google.com/?q=$lat,$lng" else "GPS Unavailable"
            val battery = getBatteryPercentage(context)
            val carrier = getCarrierName(context)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())

            Thread {
                sendEmailAlert(context, title, mapLink, battery, carrier, timestamp, photoFile)
                syncToFirebaseDashboard(context, title, lat, lng, battery, carrier, timestamp, photoFile)
            }.start()
        }
    }

    private fun sendEmailAlert(
        context: Context,
        subjectText: String,
        mapLink: String,
        battery: Int,
        carrier: String,
        timestamp: String,
        photoFile: File?
    ) {
        val prefs = SecureVault.getPrefs(context)
        val sender = prefs.getString("sender_email", "") ?: ""
        val appPass = prefs.getString("app_password", "") ?: ""
        val receiver = prefs.getString("receiver_email", "") ?: ""
        if (sender.isEmpty() || appPass.isEmpty() || receiver.isEmpty()) return

        try {
            val props = Properties().apply {
                put("mail.smtp.auth", "true")
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.host", "smtp.gmail.com")
                put("mail.smtp.port", "587")
            }

            val session = Session.getInstance(props, object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(sender, appPass)
                }
            })

            val message = MimeMessage(session).apply {
                setFrom(InternetAddress(sender, "Netrix Security Engine"))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(receiver))
                subject = "NETRIX ALERT: $subjectText"
            }

            val bodyText = "NETRIX SECURITY REPORT
" +
                    "----------------------------------------
" +
                    "Event: $subjectText
" +
                    "Time: $timestamp
" +
                    "Battery: $battery%
" +
                    "Active Carrier: $carrier
" +
                    "Live Location: $mapLink"

            val textPart = MimeBodyPart().apply {
                setText(bodyText)
            }

            val multipart = MimeMultipart().apply {
                addBodyPart(textPart)
                if (photoFile != null && photoFile.exists()) {
                    val attachPart = MimeBodyPart().apply {
                        dataHandler = DataHandler(FileDataSource(photoFile))
                        fileName = photoFile.name
                    }
                    addBodyPart(attachPart)
                }
            }

            message.setContent(multipart)
            Transport.send(message)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun syncToFirebaseDashboard(
        context: Context,
        alertMsg: String,
        lat: Double,
        lng: Double,
        battery: Int,
        carrier: String,
        timestamp: String,
        photoFile: File?
    ) {
        val prefs = SecureVault.getPrefs(context)
        val dbUrl = prefs.getString("firebase_url", "") ?: ""
        val deviceId = prefs.getString("device_id", "") ?: ""
        val pin = prefs.getString("secret_pin", "") ?: ""
        if (dbUrl.isEmpty() || deviceId.isEmpty()) return

        try {
            val client = OkHttpClient()
            val jsonType = "application/json; charset=utf-8".toMediaType()

            val updateJson = JSONObject().apply {
                put("pin", pin)
                put("status", alertMsg)
                put("lat", lat)
                put("lng", lng)
                put("battery", battery)
                put("simCarrier", carrier)
                put("updatedAt", timestamp)
                if (photoFile != null && photoFile.exists()) {
                    val bytes = photoFile.readBytes()
                    put("intruderPhotoBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                }
            }

            val patchReq = Request.Builder()
                .url("$dbUrl/devices/$deviceId.json")
                .patch(updateJson.toString().toRequestBody(jsonType))
                .build()
            client.newCall(patchReq).execute().close()

            val logJson = JSONObject().apply {
                put("time", timestamp)
                put("message", alertMsg)
            }
            val logReq = Request.Builder()
                .url("$dbUrl/devices/$deviceId/alerts.json")
                .post(logJson.toString().toRequestBody(jsonType))
                .build()
            client.newCall(logReq).execute().close()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    private fun getBatteryPercentage(context: Context): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else 0
    }

    private fun getCarrierName(context: Context): String {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            tm.networkOperatorName.ifEmpty { "No SIM" }
        } catch (_: Exception) { "Unknown" }
    }
}
