package ru.speedtimer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import android.view.Gravity
import android.graphics.Typeface
import android.content.Context

class MainActivity : Activity() {
    private val req = 42
    private lateinit var threshold: EditText
    private lateinit var duration: EditText
    private lateinit var resetDelay: EditText
    private lateinit var warn1: EditText
    private lateinit var warn2: EditText
    private lateinit var flash: CheckBox
    private lateinit var sound: CheckBox
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 20)
        }
        val title = TextView(this).apply {
            text = "SPEED TIMER"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        layout.addView(title)
        status = TextView(this).apply {
            text = "Готов к запуску"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 18)
        }
        layout.addView(status)

        threshold = field(layout, "Порог скорости, км/ч", p.getInt("threshold", 95).toString())
        duration = field(layout, "Отсчёт, секунд", p.getInt("duration", 180).toString())
        resetDelay = field(layout, "Сброс после скорости ниже порога, секунд", p.getInt("reset", 20).toString())
        warn1 = field(layout, "Первое предупреждение, секунд до конца", p.getInt("warn1", 30).toString())
        warn2 = field(layout, "Громкое предупреждение, секунд до конца", p.getInt("warn2", 15).toString())

        flash = CheckBox(this).apply { text = "Вспышка на втором предупреждении"; isChecked = p.getBoolean("flash", true) }
        sound = CheckBox(this).apply { text = "Звуковые предупреждения"; isChecked = p.getBoolean("sound", true) }
        layout.addView(flash); layout.addView(sound)

        val start = Button(this).apply { text = "СОХРАНИТЬ И ЗАПУСТИТЬ МОНИТОРИНГ" }
        start.setOnClickListener {
            val t = threshold.text.toString().toIntOrNull()
            val d = duration.text.toString().toIntOrNull()
            val r = resetDelay.text.toString().toIntOrNull()
            val w1 = warn1.text.toString().toIntOrNull()
            val w2 = warn2.text.toString().toIntOrNull()
            if (t == null || d == null || r == null || w1 == null || w2 == null ||
                t !in 1..250 || d !in 10..7200 || r !in 1..600 ||
                w1 !in 1..d || w2 !in 1..d || w2 >= w1) {
                Toast.makeText(this, "Проверь настройки. Второе предупреждение должно быть ближе к концу.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            p.edit().putInt("threshold", t).putInt("duration", d).putInt("reset", r)
                .putInt("warn1", w1).putInt("warn2", w2)
                .putBoolean("flash", flash.isChecked).putBoolean("sound", sound.isChecked).apply()
            requestAndStart()
        }
        layout.addView(start)

        val stop = Button(this).apply { text = "ОСТАНОВИТЬ МОНИТОРИНГ" }
        stop.setOnClickListener { stopService(Intent(this, SpeedService::class.java)); status.text = "Мониторинг остановлен" }
        layout.addView(stop)

        val note = TextView(this).apply {
            text = "Работа в фоне: после запуска появится постоянное уведомление. Для надёжной работы разреши геолокацию и уведомления. GPS может ошибаться — проверяй показания и не отвлекайся за рулём."
            textSize = 13f
            setPadding(0, 18, 0, 0)
        }
        layout.addView(note)
        setContentView(ScrollView(this).apply { addView(layout) })
    }

    private fun field(parent: LinearLayout, label: String, value: String): EditText {
        parent.addView(TextView(this).apply { text = label; textSize = 14f; setPadding(0, 10, 0, 2) })
        val e = EditText(this).apply { setText(value); inputType = android.text.InputType.TYPE_CLASS_NUMBER; textSize = 18f }
        parent.addView(e)
        return e
    }

    private fun requestAndStart() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        permissions.add(Manifest.permission.CAMERA)
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), req)
        else startMonitor()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == req) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) startMonitor()
            else Toast.makeText(this, "Без разрешения на геолокацию приложение не сможет измерять скорость.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startMonitor() {
        val i = Intent(this, SpeedService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        status.text = "Мониторинг запущен — можно свернуть приложение"
    }
}
