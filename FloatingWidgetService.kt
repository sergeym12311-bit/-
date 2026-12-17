package ru.speedtimer

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class FloatingWidgetService : Service() {
    private lateinit var wm: WindowManager
    private var panel: View? = null
    private lateinit var speed: TextView
    private lateinit var timer: TextView
    private lateinit var state: TextView
    private lateinit var params: WindowManager.LayoutParams
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != MainActivity.ACTION_STATUS) return
            val kmh = intent.getFloatExtra(MainActivity.EXTRA_SPEED, 0f)
            val left = intent.getLongExtra(MainActivity.EXTRA_REMAINING, 180_000L)
            val paused = intent.getBooleanExtra(MainActivity.EXTRA_PAUSED, true)
            speed.text = String.format(Locale.getDefault(), "%.0f", kmh)
            val threshold = getSharedPreferences("settings", MODE_PRIVATE).getInt("threshold", 95)
            speed.setTextColor(if (kmh >= threshold) 0xFFFF3030.toInt() else Color.WHITE)
            val sec = (left.coerceAtLeast(0L) / 1000L).toInt()
            timer.text = "%02d:%02d".format(sec / 60, sec % 60)
            state.text = if (left <= 0L) "ВРЕМЯ ВЫШЛО" else if (paused) "ПАУЗА" else "ОТСЧЁТ"
            val total = getSharedPreferences("settings", MODE_PRIVATE).getInt("duration", 180) * 1000L
            val p = if (total > 0) (left.toFloat() / total).coerceIn(0f, 1f) else 1f
            timer.setTextColor(Color.rgb(255, (255 * p).toInt(), (255 * p).toInt()))
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Нет разрешения показывать виджет поверх окон", Toast.LENGTH_LONG).show()
            stopSelf(); return
        }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        buildWidget()
        val filter = IntentFilter(MainActivity.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        else { @Suppress("DEPRECATION") registerReceiver(receiver, filter) }
        registered = true
    }

    private fun buildWidget() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(0xEE301044.toInt()); cornerRadius = dp(18).toFloat()
                setStroke(dp(2), 0xFFE5007D.toInt())
            }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply {
            text = "SPEED TIMER"; textSize = 11f; setTextColor(0xFFFF8AC8.toInt())
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, dp(22), 1f))
        top.addView(TextView(this).apply {
            text = "×"; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setOnClickListener { stopSelf() }
        }, LinearLayout.LayoutParams(dp(28), dp(24)))
        box.addView(top)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        speed = TextView(this).apply {
            text = "—"; textSize = 34f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        }
        row.addView(speed, LinearLayout.LayoutParams(0, dp(48), 1f))
        timer = TextView(this).apply {
            text = "03:00"; textSize = 26f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        row.addView(timer, LinearLayout.LayoutParams(0, dp(48), 1f))
        box.addView(row)
        state = TextView(this).apply { text = "ОЖИДАНИЕ"; textSize = 10f; setTextColor(0xFFFF8AC8.toInt()) }
        box.addView(state)
        box.setOnClickListener { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        box.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0f; private var startY = 0f
            private var initialX = 0; private var initialY = 0
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = event.rawX; startY = event.rawY
                        initialX = params.x; initialY = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initialX + (event.rawX - startX).toInt()
                        params.y = initialY + (event.rawY - startY).toInt()
                        try { wm.updateViewLayout(v, params) } catch (_: Exception) { }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (kotlin.math.abs(event.rawX - startX) < dp(8) && kotlin.math.abs(event.rawY - startY) < dp(8))
                            startActivity(Intent(this@FloatingWidgetService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        return true
                    }
                }
                return true
            }
        })
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                   else WindowManager.LayoutParams.TYPE_PHONE
        params = WindowManager.LayoutParams(dp(250), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(12); y = dp(120)
            }
        panel = box
        try { wm.addView(box, params) } catch (_: Exception) { stopSelf() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (registered) try { unregisterReceiver(receiver) } catch (_: Exception) { }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        panel = null
        super.onDestroy()
    }
}
