package com.nikhil.netrix
import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.app.admin.*
import android.content.*
import android.content.pm.*
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.*
import android.telephony.TelephonyManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.*
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import java.io.*
import java.text.SimpleDateFormat
import java.util.*
import javax.mail.*
import javax.mail.internet.*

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
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("netrix_ch", "Netrix", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, "netrix_ch").setContentTitle("Netrix Shield").setContentText("Securing device...").setSmallIcon(android.R.drawable.ic_lock_idle_lock).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(901, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA) else startForeground(901, n)
        capture(title); return START_NOT_STICKY
    }
    @SuppressLint("MissingPermission")
    private fun capture(title: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { AlertDispatcher.dispatchAlert(this, title, null); stopSelf(); return }
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val fid = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT } ?: run { AlertDispatcher.dispatchAlert(this, title, null); stopSelf(); return }
            val ht = HandlerThread("NetrixCam").apply { start() }; val bg = Handler(ht.looper)
            val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 1)
            val out = File(cacheDir, "intruder_${System.currentTimeMillis()}.jpg")
            cm.openCamera(fid, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    reader.setOnImageAvailableListener({ r ->
                        r.acquireLatestImage()?.let { img -> val b = img.planes[0].buffer; val arr = ByteArray(b.remaining()); b.get(arr); img.close(); FileOutputStream(out).use { it.write(arr) } }
                        cam.close(); ht.quitSafely(); AlertDispatcher.dispatchAlert(applicationContext, title, out); stopSelf()
                    }, bg)
                    val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply { addTarget(reader.surface) }
                    cam.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) { bg.postDelayed({ try { s.capture(req.build(), null, bg) } catch (_: Exception) { cam.close(); AlertDispatcher.dispatchAlert(applicationContext, title, null); stopSelf() } }, 450) }
                        override fun onConfigureFailed(s: CameraCaptureSession) { cam.close(); AlertDispatcher.dispatchAlert(applicationContext, title, null); stopSelf() }
                    }, bg)
                }
                override fun onDisconnected(cam: CameraDevice) { cam.close(); stopSelf() }
                override fun onError(cam: CameraDevice, e: Int) { cam.close(); AlertDispatcher.dispatchAlert(applicationContext, title, null); stopSelf() }
            }, bg)
        } catch (_: Exception) { AlertDispatcher.dispatchAlert(this, title, null); stopSelf() }
    }
}

object AlertDispatcher {
    private const val SENDER = "netrix.alert.system@gmail.com"
    private const val PASS = "aunuojkxxybqbvdb"
    fun triggerWithSelfie(c: Context, title: String) {
        try { ContextCompat.startForegroundService(c, Intent(c, IntruderCameraService::class.java).putExtra("alert_title", title)) } catch (_: Exception) { dispatchAlert(c, title, null) }
    }
    private fun toast(c: Context, m: String) { Handler(Looper.getMainLooper()).post { Toast.makeText(c.applicationContext, m, Toast.LENGTH_LONG).show() } }
    @SuppressLint("MissingPermission")
    fun dispatchAlert(c: Context, title: String, photo: File?) {
        LocationServices.getFusedLocationProviderClient(c).lastLocation.addOnCompleteListener { task ->
            val loc = if (task.isSuccessful) task.result else null
            val map = if (loc != null) "https://maps.google.com/?q=${loc.latitude},${loc.longitude}" else "GPS Unavailable"
            val bi = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val bat = if (scale > 0) (level * 100) / scale else 0
            val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            val sim = try { if (tm.networkOperatorName.isNullOrEmpty()) "No SIM" else tm.networkOperatorName } catch (_: Exception) { "Unknown" }
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            Thread {
                val r = c.getSharedPreferences("netrix_prefs", Context.MODE_PRIVATE).getString("receiver_email", "") ?: ""
                if (r.isEmpty()) return@Thread
                try {
                    val p = Properties().apply { put("mail.smtp.auth", "true"); put("mail.smtp.starttls.enable", "true"); put("mail.smtp.host", "smtp.gmail.com"); put("mail.smtp.port", "587") }
                    val ses = Session.getInstance(p, object : Authenticator() { override fun getPasswordAuthentication() = PasswordAuthentication(SENDER, PASS) })
                    val msg = MimeMessage(ses).apply { setFrom(InternetAddress(SENDER, "Netrix Security")); setRecipients(Message.RecipientType.TO, InternetAddress.parse(r)); subject = "NETRIX ALERT: $title" }
                    val mp = MimeMultipart()
                    val camNote = if (photo != null && photo.exists()) "Attached (Front Camera)" else "Unavailable"
                    mp.addBodyPart(MimeBodyPart().apply { setText("Event: $title\nTime: $ts\nBattery: $bat%\nSIM: $sim\nSelfie: $camNote\nLocation: $map") })
                    if (photo != null && photo.exists()) mp.addBodyPart(MimeBodyPart().apply { attachFile(photo) })
                    msg.setContent(mp); Transport.send(msg); toast(c, "Selfie + Alert Sent to $r!")
                } catch (e: Exception) { toast(c, "Mail Error: ${e.message}") }
            }.start()
        }
    }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val etPhone = findViewById<EditText>(R.id.etEmergencyPhone); val etEmail = findViewById<EditText>(R.id.etOwnerEmail)
        val etPin = findViewById<EditText>(R.id.etSecretPin); val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val prefs = getSharedPreferences("netrix_prefs", Context.MODE_PRIVATE)
        etPhone.setText(prefs.getString("alt_phone", "")); etEmail.setText(prefs.getString("receiver_email", "")); etPin.setText(prefs.getString("secret_pin", ""))
        fun updateUI() {
            val on = prefs.getBoolean("shield_active", false)
            tvStatus.text = if (on) "Status: NETRIX SHIELD ACTIVE & PROTECTED" else "Status: Protection Inactive"
            tvStatus.setTextColor(if (on) 0xFF4ADE80.toInt() else 0xFFF87171.toInt())
        }
        updateUI()
        findViewById<Button>(R.id.btnActivateShield).setOnClickListener {
            val p = etPhone.text.toString().trim(); val e = etEmail.text.toString().trim(); val pin = etPin.text.toString().trim()
            if (p.length < 10 || !e.contains("@") || pin.length < 4) { Toast.makeText(this, "Enter valid Number, Gmail & 4-digit PIN", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            prefs.edit().putString("alt_phone", p).putString("receiver_email", e).putString("secret_pin", pin).putBoolean("shield_active", true).apply()
            updateUI()
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_STATE), 101)
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val comp = ComponentName(this, NetrixAdminReceiver::class.java)
            if (!dpm.isAdminActive(comp)) startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, comp as Parcelable))
            AlertDispatcher.triggerWithSelfie(this, "Netrix Protection Activated")
        }
        findViewById<Button>(R.id.btnTestAlert).setOnClickListener {
            val e = etEmail.text.toString().trim()
            if (!e.contains("@")) { Toast.makeText(this, "Enter Gmail ID first", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            prefs.edit().putString("receiver_email", e).apply()
            Toast.makeText(this, "Capturing selfie & sending to $e...", Toast.LENGTH_SHORT).show()
            AlertDispatcher.triggerWithSelfie(this, "Test Selfie Alert - Netrix Shield")
        }
    }
}
