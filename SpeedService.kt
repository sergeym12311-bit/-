package ru.speedtimer

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.*
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.Locale

class SpeedService : Service(), LocationListener {
    private lateinit var lm: LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var speedKmh = 0.0
    private var remainingMs = 0L
    private var lastTick = 0L
    private var belowSince = 0L
    private var active = false
    private var warned1 = false
    private var warned2 = false
    private var finished = false
    private var torchOn = false
    private var cameraId: String? = null
    private var tone: ToneGenerator? = null
    private val channel = "speed_timer"
    private val tick = object : Runnable {
        override fun run() {
            updateTimer()
            updateNotification()
            handler.postDelayed(this, 250)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {}
        remainingMs = getSharedPreferences("settings", MODE_PRIVATE).getInt("duration", 180) * 1000L
        startForeground(1, notification("Ожидание GPS…"))
        try {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this, Looper.getMainLooper())
            }
        } catch (e: Exception) { Log.e("SpeedService", "Location request failed", e) }
        lastTick = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onLocationChanged(location: Location) {
        if (location.hasAccuracy() && location.accuracy > 35f) return
        speedKmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val threshold = prefs.getInt("threshold", 95)
        val now = SystemClock.elapsedRealtime()
        if (speedKmh >= threshold) {
            belowSince = 0L
            if (!active && !finished) {
                active = true
                lastTick = now
            } else if (active && remainingMs > 0) {
                lastTick = now
            }
        } else {
            if (belowSince == 0L) belowSince = now
            active = false
            if (now - belowSince >= prefs.getInt("reset", 20) * 1000L) resetTimer()
        }
        updateNotification()
    }

    private fun updateTimer() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTick).coerceAtLeast(0L)
        lastTick = now
        if (active && !finished && remainingMs > 0) {
            remainingMs = (remainingMs - delta).coerceAtLeast(0L)
            val p = getSharedPreferences("settings", MODE_PRIVATE)
            val d = p.getInt("duration", 180) * 1000L
            val warn1 = p.getInt("warn1", 30) * 1000L
            val warn2 = p.getInt("warn2", 15) * 1000L
            if (!warned1 && remainingMs <= warn1 && remainingMs > warn2) {
                warned1 = true
                if (p.getBoolean("sound", true)) beep(false)
            }
            if (!warned2 && remainingMs <= warn2 && remainingMs > 0) {
                warned2 = true
                if (p.getBoolean("sound", true)) beep(true)
                if (p.getBoolean("flash", true)) flashFor(5000L)
            }
            if (remainingMs == 0L) {
                finished = true
                if (p.getBoolean("sound", true)) beep(true)
            }
        }
    }

    private fun resetTimer() {
        remainingMs = getSharedPreferences("settings", MODE_PRIVATE).getInt("duration", 180) * 1000L
        active = false
        finished = false
        warned1 = false
        warned2 = false
        belowSince = 0L
        turnFlashOff()
    }

    private fun beep(loud: Boolean) {
        try {
            tone?.startTone(if (loud) ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD else ToneGenerator.TONE_PROP_BEEP, if (loud) 900 else 250)
        } catch (_: Exception) {}
    }

    private fun flashFor(ms: Long) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        val id = cameraId ?: return
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cm.setTorchMode(id, true); torchOn = true
            handler.postDelayed({ turnFlashOff() }, ms)
        } catch (_: Exception) {}
    }

    private fun turnFlashOff() {
        if (!torchOn) return
        try {
            cameraId?.let { (getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(it, false) }
        } catch (_: Exception) {}
        torchOn = false
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val c = NotificationChannel(channel, "Speed Timer", NotificationManager.IMPORTANCE_LOW)
            c.description = "Фоновый контроль скорости и таймера"
            getSystemService(NotificationManager::class.java).createNotificationChannel(c)
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, StopReceiverService::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Speed Timer • ${String.format(Locale.US, "%.0f", speedKmh)} км/ч")
            .setContentText(text)
            .setContentIntent(open).setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Стоп", stop)
            .build()
    }

    private fun updateNotification() {
        val text = if (remainingMs > 0) "Осталось ${format(remainingMs)}" else if (finished) "Время вышло!" else "Ожидание превышения порога"
        getSystemService(NotificationManager::class.java).notify(1, notification(text))
    }

    private fun format(ms: Long): String {
        val s = (ms / 1000).toInt()
        return "%02d:%02d".format(s / 60, s % 60)
    }

    override fun onBind(intent: Intent?) = null
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { lm.removeUpdates(this) } catch (_: Exception) {}
        turnFlashOff()
        tone?.release()
        super.onDestroy()
    }
}
