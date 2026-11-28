package com.egron.lampan

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.util.Log

class TvStartupService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("tv_startup", "Запуск Lampan", NotificationManager.IMPORTANCE_DEFAULT))
        val launch = Intent(this, TvBootActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("TV_BOOT", true)
        val pending = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "tv_startup")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Lampan TV")
            .setContentText("Подключение колонки. Нажмите, если звук не запустился.")
            .setContentIntent(pending).setAutoCancel(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(734, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(734, notification)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            Log.i("LampanTV", "Boot coordinator attempting activity launch")
            runCatching { startActivity(launch) }.onFailure { Log.w("LampanTV", "Boot launch failed", it) }
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf(startId)
        }, 20000)
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
