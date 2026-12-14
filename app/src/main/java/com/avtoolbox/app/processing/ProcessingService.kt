package com.avtoolbox.app.processing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.avtoolbox.app.ui.MainActivity

/**
 * 媒体处理前台服务。
 * 当前为最小闭环占位实现；后续接入 FFmpeg 时在此执行转码并回传进度。
 */
class ProcessingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "正在处理"
        startForeground(NOTIFICATION_ID, buildNotification(title, 0))
        return START_NOT_STICKY
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "媒体处理", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(title: String, progress: Int): android.app.Notification {
        val intent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("处理中…")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, progress, progress < 0)
            .setContentIntent(intent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "processing"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_TITLE = "extra_title"
    }
}
