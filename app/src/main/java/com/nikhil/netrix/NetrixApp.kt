package com.nikhil.netrix

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.media.ImageReader
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Parcelable
import android.os.UserHandle
import android.telephony.TelephonyManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import javax.activation.DataHandler
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.util.ByteArrayDataSource

class NetrixAdminReceiver : DeviceAdminReceiver() {
    override fun onPasswordFailed(c: Context, i: Intent, u: UserHandle) {
        super.onPasswordFailed(c, i, u)
        AlertDispatcher.triggerWithSelfie(c, "Wrong PIN / Unlock Attempt Detected!")
    }
}

class IntruderCameraService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val title = i?.getStringExtra("alert_title") ?: "Security Alert"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("netrix_ch", "Netrix", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(this, "netrix_ch")
            .setContentTitle("Netrix Shield")
            .setContentText("Securing device...")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(901, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(901, n)
        }
        capture(title)
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun capture(title: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            AlertDispatcher.dispatchAlert(this, title, null)
            stopSelf()
            return
        }
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            var fid: String? = null
            for (id in cm.cameraIdList) {
                val facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    fid = id
                    break
                }
            }
            if (fid == null) {
                AlertDispatcher.dispatchAlert(this, title, null)
                stopSelf()
                return
            }
            val ht = HandlerThread("NetrixCam")
            ht.start()
            val bg = Handler(ht.looper)
            val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 1)
            val out = File(cacheDir, "intruder_${System.currentTimeMillis()}.jpg")
            cm.openCamera(fid, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    reader.setOnImageAvailableListener({ r ->
                        val img = r.acquireLatestImage()
                        if (img != null) {
                            val b = img.planes[0].buffer
                            val arr = ByteArray(b.remaining())
                            b.get(arr)
                            img.close()
                            FileOutputStream(out).use { it.write(arr) }
                        }
                        cam.close()
                        ht.quitSafely()
                        AlertDispatcher.dispatchAlert(applicationContext, title, out)
                        stopSelf()
                    }, bg)
                    val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                    req.addTarget(reader.surface)
                    cam.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) {
                            bg.postDelayed({
                                try {
                                    s.capture(req.build(), null, bg)
                                } catch (_: Exception) {
                                    cam.close()
                                    AlertDispatcher.dispatchAlert(applicationContext, title, null)
                                    stopSelf()
                                }
                            }, 450)
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) {
                            cam.close()
                            AlertDispatcher.dispatchAlert(applicationContext, title, null)
                            stopSelf()
                        }
                    }, bg)
                }
                override fun onDisconnected(cam: CameraDevice) {
                    cam.close()
                    stopSelf()
                }
                override fun onError(cam: CameraDevice, e: Int) {
                    cam.close()
                    AlertDispatcher.dispatchAlert(applicationContext, title, null)
                    stopSelf()
                }
            }, bg)
        } catch (_: Exception) {
            AlertDispatcher.dispatchAlert(this, title, null)
            stopSelf()
        }
    }
}

object AlertDispatcher {
    private const val SENDER = "netrix.alert.system@gmail.com"
    private const val PASS = "aunuojkxxybqbvdb"

    fun triggerWithSelfie(c: Context, title: String) {
        try {
            val svc = Intent(c, IntruderCameraService::class.java)
            svc.putExtra("alert_title", title)
            ContextCompat.startForegroundService(c, svc)
        } catch (_: Exception) {
            dispatchAlert(c, title, null)
        }
    }

    private fun toast(c: Context, m: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(c.applicationContext, m, Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun fallbackLoc(c: Context): Location? {
        return try {
            val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun dispatchAlert(c: Context, title: String, photo: File?) {
        val client = LocationServices.getFusedLocationProviderClient(c)
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnCompleteListener { task ->
            val loc = (if (task.isSuccessful) task.result else null) ?: fallbackLoc(c)
            val map = if (loc != null) "https://maps.google.com/?q=${loc.latitude},${loc.longitude}" else "GPS Unavailable (Enable Location)"
            sendMail(c, title, photo, map)
        }
    }

    private fun sendMail(c: Context, title: String, photo: File?, map: String) {
        val bi = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val bat = if (scale > 0) (level * 100) / scale else 0
        val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val sim = try {
            if (tm.networkOperatorName.isNullOrEmpty()) "No SIM" else tm.networkOperatorName
        } catch (_: Exception) {
            "Unknown"
        }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        Thread {
            val r = (c.getSharedPreferences("netrix_prefs", Context.MODE_PRIVATE).getString("receiver_email", "") ?: "").trim()
            if (r.isEmpty()) return@Thread
            try {
                val p = Properties()
                p["mail.smtp.auth"] = "true"
                p["mail.smtp.starttls.enable"] = "true"
                p["mail.smtp.host"] = "smtp.gmail.com"
                p["mail.smtp.port"] = "587"
                val ses = Session.getInstance(p, object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication {
                        return PasswordAuthentication(SENDER, PASS)
                    }
                })
                val msg = MimeMessage(ses)
                msg.setFrom(InternetAddress(SENDER, "Netrix Security"))
                msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(r))
                msg.subject = "NETRIX ALERT: $title ($ts)"
                val mp = MimeMultipart()
                val hasPhoto = photo != null && photo.exists() && photo.length() > 0
                val camNote = if (hasPhoto) "Attached (Front Camera)" else "Unavailable"
                val body = MimeBodyPart()
                body.setText("Event: $title\nTime: $ts\nBattery: $bat%\nSIM: $sim\nSelfie: $camNote\nLocation: $map")
                mp.addBodyPart(body)
                if (hasPhoto && photo != null) {
                    val att = MimeBodyPart()
                    att.dataHandler = DataHandler(ByteArrayDataSource(photo.readBytes(), "image/jpeg"))
                    att.fileName = photo.name
                    mp.addBodyPart(att)
                }
                msg.setContent(mp)
                Transport.send(msg)
                toast(c, "Delivered to $r!")
            } catch (e: Exception) {
                toast(c, "SMTP Error: ${e.message}")
            }
        }.start()
    }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val etPhone = findViewById<EditText>(R.id.etEmergencyPhone)
        val etEmail = findViewById<EditText>(R.id.etOwnerEmail)
        val etPin = findViewById<EditText>(R.id.etSecretPin)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val prefs = getSharedPreferences("netrix_prefs", Context.MODE_PRIVATE)
        etPhone.setText(prefs.getString("alt_phone", ""))
        etEmail.setText(prefs.getString("receiver_email", ""))
        etPin.setText(prefs.getString("secret_pin", ""))

        fun updateUI() {
            val on = prefs.getBoolean("shield_active", false)
            tvStatus.text = if (on) "Status: NETRIX SHIELD ACTIVE & PROTECTED" else "Status: Protection Inactive"
            tvStatus.setTextColor(if (on) 0xFF4ADE80.toInt() else 0xFFF87171.toInt())
        }
        updateUI()

        findViewById<Button>(R.id.btnActivateShield).setOnClickListener {
            val p = etPhone.text.toString().trim()
            val e = etEmail.text.toString().trim()
            val pin = etPin.text.toString().trim()
            if (p.length < 10 || !e.contains("@") || pin.length < 4) {
                Toast.makeText(this, "Enter valid Number, Gmail & 4-digit PIN", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.edit().putString("alt_phone", p).putString("receiver_email", e).putString("secret_pin", pin).putBoolean("shield_active", true).apply()
            updateUI()
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_PHONE_STATE), 101)
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val comp = ComponentName(this, NetrixAdminReceiver::class.java)
            if (!dpm.isAdminActive(comp)) {
                val adminIntent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                val parcelComp: Parcelable = comp
                adminIntent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, parcelComp)
                startActivity(adminIntent)
            }
            AlertDispatcher.triggerWithSelfie(this, "Netrix Protection Activated")
        }

        findViewById<Button>(R.id.btnTestAlert).setOnClickListener {
            val e = etEmail.text.toString().trim()
            if (!e.contains("@")) {
                Toast.makeText(this, "Enter Gmail ID first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.edit().putString("receiver_email", e).apply()
            Toast.makeText(this, "Capturing selfie + GPS & sending to $e...", Toast.LENGTH_SHORT).show()
            AlertDispatcher.triggerWithSelfie(this, "Test Selfie + GPS Alert")
        }
    }
}
