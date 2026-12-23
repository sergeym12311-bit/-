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
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.Locale

class SpeedService : Service(), LocationListener, TextToSpeech.OnInitListener {
    private lateinit var lm: LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var speedKmh = 0.0
    private var remainingMs = 180_000L
    private var lastTick = 0L
    private var lastGpsAt = 0L
    private var belowSince = 0L
    private var active = false
    private var warned1 = false
    private var warned2 = false
    private var finished = false
    private var wasOverLimit = false
    private var countdownMode = 0
    private var torchOn = false
    private var cameraId: String? = null
    private var tone: ToneGenerator? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val channel = "speed_timer"
    private val gpsStaleMs = 3_000L

    private val countdownBeep = object : Runnable {
        override fun run() {
            if (!active || finished || remainingMs <= 0L || remainingMs > 15_000L) {
                countdownMode = 0
                return
            }
            val loud = remainingMs <= 10_000L
            val newMode = if (loud) 2 else 1
            if (newMode != countdownMode) countdownMode = newMode
            beep(loud)
            handler.postDelayed(this, if (loud) 320L else 650L)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            updateTimer()
            publishStatus()
            updateNotification()
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        tone = try { ToneGenerator(AudioManager.STREAM_ALARM, 100) } catch (_: Exception) { null }
        tts = TextToSpeech(this, this)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(
                    android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true
            }
        } catch (_: Exception) { }
        remainingMs = getSharedPreferences("settings", MODE_PRIVATE)
            .getInt("duration", 180).coerceIn(10, 7200) * 1000L
        startForeground(1, notification("Ожидание GPS…"))
        try {
            val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (fine || coarse) {
                lm.requestLocationUpdates(
                    if (fine) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER,
                    500L, 0f, this, Looper.getMainLooper()
                )
            }
        } catch (e: Exception) { Log.e("SpeedService", "Location request failed", e) }
        lastTick = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            val languageResult = engine.setLanguage(Locale("ru", "RU"))
            val selectedVoice = getSharedPreferences("settings", MODE_PRIVATE)
                .getString("tts_voice", null)

            if (!selectedVoice.isNullOrBlank() &&
                languageResult != TextToSpeech.LANG_MISSING_DATA &&
                languageResult != TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.voices?.firstOrNull { it.name == selectedVoice }?.let {
                    engine.voice = it
                }
            }

            ttsReady = languageResult != TextToSpeech.LANG_MISSING_DATA &&
                languageResult != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onLocationChanged(location: Location) {
        if (location.hasAccuracy() && location.accuracy > 35f) return
        val now = SystemClock.elapsedRealtime()
        lastGpsAt = now
        speedKmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val threshold = prefs.getInt("threshold", 95)
        val over = speedKmh > threshold

        if (over && !wasOverLimit && prefs.getBoolean("sound", true)) {
            playOverspeedSignal()
        }
        wasOverLimit = over

        if (speedKmh >= threshold) {
            belowSince = 0L
            if (!finished && remainingMs > 0L) {
                active = true
            }
        } else {
            if (belowSince == 0L) belowSince = now

            val resetAfterMs = prefs.getInt("reset", 20).coerceIn(1, 600) * 1000L
            if (active && !finished && now - belowSince >= resetAfterMs) {
                resetTimer()
            }
        }

        publishStatus()
        updateNotification()
    }

    private fun updateTimer() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTick).coerceAtLeast(0L)
        lastTick = now

        if (lastGpsAt == 0L || now - lastGpsAt > gpsStaleMs) {
            active = false
            countdownMode = 0
            handler.removeCallbacks(countdownBeep)
            return
        }

        if (!active || finished || remainingMs <= 0L) return

        remainingMs = (remainingMs - delta).coerceAtLeast(0L)
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val warn1 = prefs.getInt("warn1", 30).coerceAtLeast(1) * 1000L
        val warn2 = prefs.getInt("warn2", 15).coerceAtLeast(1) * 1000L

        if (!warned1 && remainingMs <= warn1 && remainingMs > warn2) {
            warned1 = true
            if (prefs.getBoolean("sound", true)) {
                speakWarning("Братишка, пора притормозить", false)
            }
        }

        if (remainingMs <= 15_000L && countdownMode == 0 && prefs.getBoolean("sound", true)) {
            handler.removeCallbacks(countdownBeep)
            handler.post(countdownBeep)
        }

        if (!warned2 && remainingMs <= warn2 && remainingMs > 0L) {
            warned2 = true
            if (prefs.getBoolean("flash", true)) flashFor(5_000L)
        }

        if (remainingMs == 0L) {
            finished = true
            active = false
            countdownMode = 0
            handler.removeCallbacks(countdownBeep)
            if (prefs.getBoolean("sound", true)) {
                speakWarning("Ебать, ты лох, въебался на бабки", true)
            }
        }
    }

    private fun speakWarning(message: String, loud: Boolean) {
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val masterVolume = prefs.getInt("voice_volume", 85).coerceIn(0, 100) / 100f
        val level = (masterVolume * if (loud) 1.0f else 0.78f).coerceIn(0f, 1f)
        val engine = tts

        if (ttsReady && engine != null) {
            try {
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, level)
                    putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_ALARM)
                }
                engine.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    params,
                    "speed-warning-${SystemClock.elapsedRealtime()}"
                )
            } catch (_: Exception) {
                beep(loud)
            }
        } else {
            beep(loud)
        }
    }

    private fun playOverspeedSignal() {
        try {
            tone?.startTone(ToneGenerator.TONE_PROP_NACK, 260)
        } catch (_: Exception) { }
    }

    private fun resetTimer() {
        remainingMs = getSharedPreferences("settings", MODE_PRIVATE)
            .getInt("duration", 180).coerceIn(10, 7200) * 1000L
        active = false
        finished = false
        warned1 = false
        warned2 = false
        belowSince = 0L
        countdownMode = 0
        handler.removeCallbacks(countdownBeep)
        turnFlashOff()
        publishStatus()
    }

    private fun beep(loud: Boolean) {
        try {
            tone?.startTone(
                if (loud) ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD else ToneGenerator.TONE_PROP_BEEP,
                if (loud) 180 else 110
            )
        } catch (_: Exception) { }
    }

    private fun flashFor(ms: Long) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        val id = cameraId ?: return
        try {
            (getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(id, true)
            torchOn = true
            handler.postDelayed({ turnFlashOff() }, ms)
        } catch (_: Exception) { }
    }

    private fun turnFlashOff() {
        if (!torchOn) return
        try {
            cameraId?.let {
                (getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(it, false)
            }
        } catch (_: Exception) { }
        torchOn = false
    }

    private fun publishStatus() {
        val update = Intent(MainActivity.ACTION_STATUS).apply {
            setPackage(packageName)
            putExtra(MainActivity.EXTRA_SPEED, speedKmh.toFloat())
            putExtra(MainActivity.EXTRA_REMAINING, remainingMs)
            putExtra(MainActivity.EXTRA_PAUSED, !active)
        }
        sendBroadcast(update)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val c = NotificationChannel(channel, "Speed Timer", NotificationManager.IMPORTANCE_LOW)
            c.description = "Фоновый контроль скорости и таймера"
            getSystemService(NotificationManager::class.java).createNotificationChannel(c)
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, StopReceiverService::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Speed Timer • ${String.format(Locale.US, "%.0f", speedKmh)} км/ч")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Стоп", stop)
            .build()
    }

    private fun updateNotification() {
        val text = when {
            finished -> "Время вышло!"
            active -> "Осталось ${format(remainingMs)}"
            lastGpsAt == 0L || SystemClock.elapsedRealtime() - lastGpsAt > gpsStaleMs -> "Ожидание GPS…"
            else -> "ПАУЗА • ${format(remainingMs)}"
        }
        getSystemService(NotificationManager::class.java).notify(1, notification(text))
    }

    private fun format(ms: Long): String {
        val seconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
        return "%02d:%02d".format(seconds / 60, seconds % 60)
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { lm.removeUpdates(this) } catch (_: Exception) { }
        turnFlashOff()
        tone?.release()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
