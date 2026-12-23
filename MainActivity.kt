package ru.speedtimer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import android.widget.ScrollView
import android.widget.SeekBar
import java.util.Locale

class MainActivity : Activity() {
    companion object {
        const val ACTION_STATUS = "ru.speedtimer.STATUS"
        const val EXTRA_SPEED = "speed"
        const val EXTRA_REMAINING = "remaining"
        const val EXTRA_PAUSED = "paused"
        private const val REQUEST_PERMISSIONS = 42
        private const val WB_PURPLE = 0xFF6D2C91.toInt()
        private const val WB_PINK = 0xFFE5007D.toInt()
        private const val WHITE = Color.WHITE
        private const val RED = 0xFFFF3030.toInt()
    }

    private lateinit var speedText: TextView
    private lateinit var timerText: TextView
    private lateinit var stateText: TextView
    private lateinit var startButton: Button
    private var receiverRegistered = false
    private var previewTts: TextToSpeech? = null
    private var previewTtsReady = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_STATUS) return
            renderStatus(
                intent.getFloatExtra(EXTRA_SPEED, 0f),
                intent.getLongExtra(EXTRA_REMAINING, 180_000L),
                intent.getBooleanExtra(EXTRA_PAUSED, true)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.navigationBarColor = Color.BLACK
        window.statusBarColor = Color.TRANSPARENT

        if (Build.VERSION.SDK_INT >= 26) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = 0
        }

        previewTts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = previewTts
                if (engine != null) {
                    val languageResult = engine.setLanguage(Locale("ru", "RU"))
                    applySavedVoice(engine)
                    previewTtsReady =
                        languageResult != TextToSpeech.LANG_MISSING_DATA &&
                        languageResult != TextToSpeech.LANG_NOT_SUPPORTED
                }
            }
        }

        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(statusReceiver, filter)
        }
        receiverRegistered = true
    }

    override fun onPause() {
        if (receiverRegistered) {
            unregisterReceiver(statusReceiver)
            receiverRegistered = false
        }
        super.onPause()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(12), dp(20), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    0xFF21102F.toInt(),
                    0xFF42145D.toInt(),
                    0xFF21102F.toInt()
                )
            )
            val bgId = resources.getIdentifier("wb_truck_bg", "drawable", packageName)
            if (bgId != 0) {
                try {
                    setBackgroundResource(bgId)
                    background.alpha = 210
                } catch (_: Exception) { }
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "SPEED TIMER"
            textSize = 21f
            setTextColor(WHITE)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.08f
        }

        header.addView(title, LinearLayout.LayoutParams(0, dp(52), 1f))

        val menuButton = TextView(this).apply {
            text = "⋮"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(WHITE)
            setPadding(dp(14), 0, dp(8), 0)
            setOnClickListener { showSettingsMenu(this) }
        }

        header.addView(menuButton, LinearLayout.LayoutParams(dp(48), dp(52)))
        root.addView(header)

        val speedCard = card()

        speedCard.addView(TextView(this).apply {
            text = "ТЕКУЩАЯ СКОРОСТЬ"
            textSize = 13f
            letterSpacing = 0.12f
            setTextColor(0xFFD8C9E2.toInt())
            gravity = Gravity.CENTER
        })

        speedText = TextView(this).apply {
            text = "—"
            textSize = 88f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }

        speedCard.addView(speedText, LinearLayout.LayoutParams(-1, dp(112)))

        speedCard.addView(TextView(this).apply {
            text = "КМ/Ч"
            textSize = 15f
            letterSpacing = 0.18f
            setTextColor(0xFFE8DDF0.toInt())
            gravity = Gravity.CENTER
        })

        root.addView(
            speedCard,
            LinearLayout.LayoutParams(-1, 0, 1.05f).apply {
                topMargin = dp(12)
            }
        )

        val timerCard = card()

        timerCard.addView(TextView(this).apply {
            text = "ОСТАЛОСЬ ВРЕМЕНИ"
            textSize = 13f
            letterSpacing = 0.12f
            setTextColor(0xFFD8C9E2.toInt())
            gravity = Gravity.CENTER
        })

        timerText = TextView(this).apply {
            text = "03:00"
            textSize = 66f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }

        timerCard.addView(timerText, LinearLayout.LayoutParams(-1, dp(94)))

        stateText = TextView(this).apply {
            text = "ГОТОВ"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.1f
            setTextColor(WB_PINK)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(8))
        }

        timerCard.addView(stateText)

        root.addView(
            timerCard,
            LinearLayout.LayoutParams(-1, 0, 0.9f).apply {
                topMargin = dp(12)
            }
        )

        startButton = Button(this).apply {
            text = "ЗАПУСТИТЬ"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(WHITE)
            background = rounded(WB_PINK, 18)
            isAllCaps = false
            setOnClickListener { requestPermissionsAndStart() }
        }

        root.addView(
            startButton,
            LinearLayout.LayoutParams(-1, dp(58)).apply {
                topMargin = dp(16)
            }
        )

        val stopButton = Button(this).apply {
            text = "ОСТАНОВИТЬ"
            textSize = 14f
            setTextColor(WHITE)
            background = rounded(WB_PURPLE, 18)
            isAllCaps = false
            setOnClickListener {
                stopService(Intent(this@MainActivity, SpeedService::class.java))
                stopService(Intent(this@MainActivity, FloatingWidgetService::class.java))
                stateText.text = "ОСТАНОВЛЕН"
                startButton.text = "ЗАПУСТИТЬ"
            }
        }

        root.addView(
            stopButton,
            LinearLayout.LayoutParams(-1, dp(48)).apply {
                topMargin = dp(8)
            }
        )

        setContentView(
            ScrollView(this).apply {
                isFillViewport = true
                addView(root, LinearLayout.LayoutParams(-1, -1))
            }
        )
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(14), dp(16), dp(12))
        background = GradientDrawable().apply {
            setColor(0xDD160D20.toInt())
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), 0x66E5007D)
        }
    }

    private fun showSettingsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(Menu.NONE, 1, 1, "Настройки таймера")
        popup.menu.add(Menu.NONE, 2, 2, "Настройки предупреждений")
        popup.menu.add(Menu.NONE, 3, 3, "Включить плавающий виджет")
        popup.menu.add(Menu.NONE, 4, 4, "Убрать плавающий виджет")

        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> showTimerSettings()
                2 -> showWarningSettings()
                3 -> enableFloatingWidget()
                4 -> {
                    stopService(Intent(this, FloatingWidgetService::class.java))
                    Toast.makeText(this, "Виджет убран", Toast.LENGTH_SHORT).show()
                }
            }
            true
        }

        popup.show()
    }

    private fun enableFloatingWidget() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Разрешение для виджета")
                .setMessage(
                    "Разреши Speed Timer показываться поверх Яндекс Навигатора и других приложений. На следующем экране включи переключатель и вернись назад."
                )
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть настройки") { _, _ ->
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
                .show()
            return
        }

        startService(Intent(this, FloatingWidgetService::class.java))
        Toast.makeText(this, "Плавающий виджет включён", Toast.LENGTH_SHORT).show()
    }

    private fun showTimerSettings() {
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }

        val threshold = addNumberField(
            box, "Порог скорости, км/ч", prefs.getInt("threshold", 95)
        )
        val duration = addNumberField(
            box, "Длительность отсчёта, секунд", prefs.getInt("duration", 180)
        )
        val reset = addNumberField(
            box, "Сброс после снижения скорости, секунд", prefs.getInt("reset", 20)
        )

        AlertDialog.Builder(this)
            .setTitle("Настройки таймера")
            .setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val t = threshold.text.toString().toIntOrNull()
                val d = duration.text.toString().toIntOrNull()
                val r = reset.text.toString().toIntOrNull()

                if (t == null || d == null || r == null ||
                    t !in 1..250 || d !in 10..7200 || r !in 1..600
                ) {
                    Toast.makeText(
                        this, "Проверь введённые значения", Toast.LENGTH_LONG
                    ).show()
                } else {
                    prefs.edit()
                        .putInt("threshold", t)
                        .putInt("duration", d)
                        .putInt("reset", r)
                        .apply()

                    timerText.text = formatTime(d * 1000L)
                    Toast.makeText(
                        this, "Настройки сохранены", Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }

    private fun showWarningSettings() {
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        val first = addNumberField(
            box, "Первое предупреждение, секунд", prefs.getInt("warn1", 30)
        )
        val second = addNumberField(
            box, "Второе предупреждение, секунд", prefs.getInt("warn2", 15)
        )

        box.addView(TextView(this).apply {
            text = "Громкость голоса: ${prefs.getInt("voice_volume", 85)}%"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, dp(12), 0, 0)
            tag = "volume_label"
        })

        val volumeLabel = box.getChildAt(box.childCount - 1) as TextView

        val volume = SeekBar(this).apply {
            max = 100
            progress = prefs.getInt("voice_volume", 85).coerceIn(0, 100)

            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    volumeLabel.text = "Громкость голоса: $progress%"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        box.addView(volume, LinearLayout.LayoutParams(-1, dp(44)))

        box.addView(Button(this).apply {
            text = "🎙 Выбрать голос озвучки"
            isAllCaps = false
            setOnClickListener { showVoicePicker() }
        }, LinearLayout.LayoutParams(-1, dp(48)))

        box.addView(Button(this).apply {
            text = "▶ Прослушать первое предупреждение"
            isAllCaps = false
            setOnClickListener {
                previewWarning("Братишка, пора притормозить", volume.progress, false)
            }
        }, LinearLayout.LayoutParams(-1, dp(48)))

        box.addView(Button(this).apply {
            text = "▶ Прослушать второе предупреждение"
            isAllCaps = false
            setOnClickListener {
                previewWarning("Тормози, блядь!", volume.progress, true)
            }
        }, LinearLayout.LayoutParams(-1, dp(48)))

        val sound = android.widget.CheckBox(this).apply {
            text = "Звуковые предупреждения"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("sound", true)
        }

        val flash = android.widget.CheckBox(this).apply {
            text = "Вспышка на втором предупреждении"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("flash", true)
        }

        box.addView(sound)
        box.addView(flash)

        AlertDialog.Builder(this)
            .setTitle("Предупреждения")
            .setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val a = first.text.toString().toIntOrNull()
                val b = second.text.toString().toIntOrNull()

                if (a == null || b == null ||
                    a !in 1..7200 || b !in 1..7200 || b >= a
                ) {
                    Toast.makeText(
                        this,
                        "Второе предупреждение должно быть ближе к концу",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    prefs.edit()
                        .putInt("warn1", a)
                        .putInt("warn2", b)
                        .putInt("voice_volume", volume.progress)
                        .putBoolean("sound", sound.isChecked)
                        .putBoolean("flash", flash.isChecked)
                        .apply()
                }
            }
            .show()
    }

    private fun applySavedVoice(engine: TextToSpeech) {
        val selected = getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getString("tts_voice", null)

        if (!selected.isNullOrBlank()) {
            engine.voices?.firstOrNull { it.name == selected }?.let {
                engine.voice = it
            }
        }
    }

    private fun showVoicePicker() {
        val engine = previewTts

        if (!previewTtsReady || engine == null) {
            Toast.makeText(
                this, "Голосовой движок ещё запускается", Toast.LENGTH_SHORT
            ).show()
            return
        }

        val voices = engine.voices
            ?.filter { it.locale.language == "ru" }
            ?.sortedWith(
                compareBy<Voice>(
                    { it.isNetworkConnectionRequired },
                    { it.name }
                )
            )
            ?: emptyList()

        if (voices.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Русские голоса не найдены")
                .setMessage(
                    "Установи русский голос в настройках Android: найди раздел «Синтез речи» или «Преобразование текста в речь». Затем вернись сюда."
                )
                .setPositiveButton("Понятно", null)
                .show()
            return
        }

        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val selectedName = prefs.getString("tts_voice", engine.voice?.name)

        val labels = voices.map {
            "${it.name} — ${if (it.isNetworkConnectionRequired) "онлайн" else "офлайн"}"
        }.toTypedArray()

        val selectedIndex = voices.indexOfFirst {
            it.name == selectedName
        }.coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Выбрать голос озвучки")
            .setSingleChoiceItems(labels, selectedIndex) { dialog, which ->
                val voice = voices[which]

                try {
                    engine.voice = voice
                    prefs.edit().putString("tts_voice", voice.name).apply()

                    val volume = prefs.getInt("voice_volume", 85)
                    val params = Bundle().apply {
                        putFloat(
                            TextToSpeech.Engine.KEY_PARAM_VOLUME,
                            (volume / 100f * 0.78f).coerceIn(0f, 1f)
                        )
                    }

                    engine.speak(
                        "Братишка, пора притормозить",
                        TextToSpeech.QUEUE_FLUSH,
                        params,
                        "voice-preview-${System.currentTimeMillis()}"
                    )
                } catch (_: Exception) {
                    Toast.makeText(
                        this, "Не удалось включить этот голос", Toast.LENGTH_SHORT
                    ).show()
                }

                dialog.dismiss()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun previewWarning(message: String, volume: Int, loud: Boolean) {
        val engine = previewTts

        if (!previewTtsReady || engine == null) {
            Toast.makeText(
                this, "Голосовой движок ещё запускается", Toast.LENGTH_SHORT
            ).show()
            return
        }

        applySavedVoice(engine)

        val params = Bundle().apply {
            putFloat(
                TextToSpeech.Engine.KEY_PARAM_VOLUME,
                (volume / 100f * if (loud) 1f else 0.78f).coerceIn(0f, 1f)
            )
        }

        engine.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            params,
            "preview-${System.currentTimeMillis()}"
        )
    }

    private fun addNumberField(
        parent: LinearLayout,
        label: String,
        value: Int
    ): EditText {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, dp(2))
        })

        return EditText(this).apply {
            setSingleLine(true)
            setText(value.toString())
            setTextColor(Color.WHITE)
            setHintTextColor(0xFFAAAAAA.toInt())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            parent.addView(this)
        }
    }

    private fun requestPermissionsAndStart() {
        val required = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= 33) {
            required.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = required.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQUEST_PERMISSIONS)
        } else {
            startMonitoring()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == REQUEST_PERMISSIONS) {
            val granted =
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

            if (granted) {
                startMonitoring()
            } else {
                Toast.makeText(
                    this, "Нужно разрешение на геолокацию", Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun startMonitoring() {
        val intent = Intent(this, SpeedService::class.java)

        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }

        startButton.text = "МОНИТОРИНГ ЗАПУЩЕН"
        stateText.text = "ОЖИДАНИЕ ПОРОГА"
    }

    private fun renderStatus(
        speed: Float,
        remaining: Long,
        paused: Boolean
    ) {
        val threshold = getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("threshold", 95)

        speedText.text = String.format(Locale.getDefault(), "%.0f", speed)
        speedText.setTextColor(if (speed >= threshold) RED else WHITE)

        timerText.text = formatTime(remaining)

        val total = getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("duration", 180) * 1000L

        val ratio = if (total > 0) remaining.toFloat() / total else 1f
        val redMix = 1f - ratio.coerceIn(0f, 1f)
        val green = (255 * (1f - redMix)).toInt().coerceIn(0, 255)

        timerText.setTextColor(Color.rgb(255, green, green))

        stateText.text = when {
            remaining <= 0L -> "ВРЕМЯ ВЫШЛО"
            paused -> "ПАУЗА"
            else -> "ОТСЧЁТ ИДЁТ"
        }

        startButton.text = "МОНИТОРИНГ ЗАПУЩЕН"
    }

    private fun formatTime(ms: Long): String {
        val seconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
        return "%02d:%02d".format(seconds / 60, seconds % 60)
    }

    private fun rounded(color: Int, radiusDp: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        previewTts?.stop()
        previewTts?.shutdown()
        previewTts = null
        super.onDestroy()
    }
}
