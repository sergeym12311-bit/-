package ru.speedtimer

import android.app.Service
import android.content.Intent
import android.os.IBinder

class StopReceiverService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopService(Intent(this, SpeedService::class.java))
        stopSelf()
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
