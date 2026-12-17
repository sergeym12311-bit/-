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
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import android.widget.ScrollView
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

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_STATUS) return
            val speed = intent.getFloatExtra(EXTRA_SPEED, 0f)
            val remaining = intent.getLongExtra(EXTRA_REMAINING, 180_000L)
            val paused = intent.getBooleanExtra(EXTRA_PAUSED, true)
            renderStatus(speed, remaining, paused)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                intArrayOf(0xFF21102F.toInt(), 0xFF42145D.toInt(), 0xFF21102F.toInt())
            )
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
        val speedCaption = TextView(this).apply {
            text = "ТЕКУЩАЯ СКОРОСТЬ"
            textSize = 13f
            letterSpacing = 0.12f
            setTextColor(0xFFD8C9E2.toInt())
            gravity = Gravity.CENTER
        }
        speedCard.addView(speedCaption)

        speedText = TextView(this).apply {
            text = "—"
            textSize = 88f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        speedCard.addView(speedText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(112)
        ))

        val units = TextView(this).apply {
            text = "КМ/Ч"
            textSize = 15f
            letterSpacing = 0.18f
            setTextColor(0xFFE8DDF0.toInt())
            gravity = Gravity.CENTER
        }
        speedCard.addView(units)
        root.addView(speedCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.05f
        ).apply { topMargin = dp(12) })

        val timerCard = card()
        val timerCaption = TextView(this).apply {
            text = "ОСТАЛОСЬ ВРЕМЕНИ"
            textSize = 13f
            letterSpacing = 0.12f
            setTextColor(0xFFD8C9E2.toInt())
            gravity = Gravity.CENTER
        }
        timerCard.addView(timerCaption)

        timerText = TextView(this).apply {
            text = "03:00"
            textSize = 66f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        timerCard.addView(timerText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(94)
        ))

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
        root.addView(timerCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.9f
        ).apply { topMargin = dp(12) })

        startButton = Button(this).apply {
            text = "ЗАПУСТИТЬ"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(WHITE)
            background = rounded(WB_PINK, 18)
            isAllCaps = false
            setOnClickListener { requestPermissionsAndStart() }
        }
        root.addView(startButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(58)
        ).apply { topMargin = dp(16) })

        val stopButton = Button(this).apply {
            text = "ОСТАНОВИТЬ"
            textSize = 14f
            setTextColor(WHITE)
            background = rounded(WB_PURPLE, 18)
            isAllCaps = false
            setOnClickListener {
                stopService(Intent(this@MainActivity, SpeedService::class.java))
                stateText.text = "ОСТАНОВЛЕН"
                startButton.text = "ЗАПУСТИТЬ"
            }
        }
        root.addView(stopButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(8) })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root, ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.MATCH_PARENT
            ))
        })
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(14), dp(16), dp(12))
        background = GradientDrawable().apply {
            setColor(0xAA160D20.toInt())
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), 0x66E5007D)
        }
    }

    private fun showSettingsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(Menu.NONE, 1, 1, "Настройки таймера")
        popup.menu.add(Menu.NONE, 2, 2, "Настройки предупреждений")
        popup.menu.add(Menu.NONE, 3, 3, "Плавающий виджет")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> showTimerSettings()
                2 -> showWarningSettings()
                3 -> Toast.makeText(this, "Плавающий виджет добавим следующим этапом", Toast.LENGTH_LONG).show()
            }
            true
        }
        popup.show()
    }

    private fun showTimerSettings() {
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val threshold = addNumberField(box, "Порог скорости, км/ч", prefs.getInt("threshold", 95))
        val duration = addNumberField(box, "Длительность отсчёта, секунд", prefs.getInt("duration", 180))
        val reset = addNumberField(box, "Сброс после снижения скорости, секунд", prefs.getInt("reset", 20))
        AlertDialog.Builder(this)
            .setTitle("Настройки таймера")
            .setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val t = threshold.text.toString().toIntOrNull()
                val d = duration.text.toString().toIntOrNull()
                val r = reset.text.toString().toIntOrNull()
                if (t == null || d == null || r == null || t !in 1..250 || d !in 10..7200 || r !in 1..600) {
                    Toast.makeText(this, "Проверь введённые значения", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putInt("threshold", t).putInt("duration", d).putInt("reset", r).apply()
                    timerText.text = formatTime(d * 1000L)
                    Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun showWarningSettings() {
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val first = addNumberField(box, "Первое предупреждение, секунд", prefs.getInt("warn1", 30))
        val second = addNumberField(box, "Второе предупреждение, секунд", prefs.getInt("warn2", 15))
        val sound = android.widget.CheckBox(this).apply {
            text = "Звуковые предупреждения"
            setTextColor(Color.BLACK)
            isChecked = prefs.getBoolean("sound", true)
        }
        val flash = android.widget.CheckBox(this).apply {
            text = "Вспышка на втором предупреждении"
            setTextColor(Color.BLACK)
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
                if (a == null || b == null || a !in 1..7200 || b !in 1..7200 || b >= a) {
                    Toast.makeText(this, "Второе предупреждение должно быть ближе к концу", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putInt("warn1", a).putInt("warn2", b)
                        .putBoolean("sound", sound.isChecked)
                        .putBoolean("flash", flash.isChecked).apply()
                    Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun addNumberField(parent: LinearLayout, label: String, value: Int): EditText {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.BLACK)
            setPadding(0, dp(8), 0, dp(2))
        })
        return EditText(this).apply {
            setSingleLine(true)
            setText(value.toString())
            setTextColor(Color.BLACK)
            setHintTextColor(0xFF777777.toInt())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            parent.addView(this)
        }
    }

    private fun requestPermissionsAndStart() {
        val required = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), REQUEST_PERMISSIONS)
        else startMonitoring()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSIONS) {
            val locationGranted =
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (locationGranted) startMonitoring()
            else Toast.makeText(this, "Нужно разрешение на геолокацию", Toast.LENGTH_LONG).show()
        }
    }

    private fun startMonitoring() {
        val intent = Intent(this, SpeedService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        startButton.text = "МОНИТОРИНГ ЗАПУЩЕН"
        stateText.text = "ОЖИДАНИЕ ПОРОГА"
    }

    private fun renderStatus(speed: Float, remaining: Long, paused: Boolean) {
        val threshold = getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("threshold", 95)
        speedText.text = String.format(Locale.getDefault(), "%.0f", speed)
        speedText.setTextColor(if (speed >= threshold) RED else WHITE)
        timerText.text = formatTime(remaining)
        val total = getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("duration", 180) * 1000L
        val ratio = if (total > 0) remaining.toFloat() / total else 1f
        timerText.setTextColor(if (ratio <= 0.25f) RED else WHITE)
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

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
