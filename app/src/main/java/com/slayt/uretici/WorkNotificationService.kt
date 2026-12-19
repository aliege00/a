package com.slayt.uretici

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Uzun süren üretim ve indirme işleri için bildirimli ön plan servisi.
 * Görünen metin her zaman en son değerdir; başlangıç bildirimi de bu metni kullanır,
 * böylece ilk güncelleme eski metinle ezilmez. Tüm güncellemeler tek bildirim kimliğini kullanır.
 */
class WorkNotificationService : Service() {

    private var foregroundStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
                val notif = build(title, latestText, latestProgress)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } else {
                    startForeground(NOTIFICATION_ID, notif)
                }
                foregroundStarted = true
            }
            ACTION_UPDATE -> {
                // Servis ön planda değilken notify ayrı bir bildirim bırakır ve sonra
                // sahipsiz kalır; yalnızca ön plan bildirimi varken aynı kimliği güncelle.
                if (foregroundStarted) {
                    val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIFICATION_ID, build(title, latestText, latestProgress))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        foregroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun build(title: String, text: String, progress: Int?): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_slayt)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setProgress(100, progress?.coerceIn(0, 100) ?: 0, progress == null)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "uretim"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.slayt.uretici.action.START"
        const val ACTION_UPDATE = "com.slayt.uretici.action.UPDATE"
        const val EXTRA_TITLE = "title"

        @Volatile
        private var latestText: String = ""

        @Volatile
        private var latestProgress: Int? = null

        /** Başlangıç ve güncelleme bildirimlerinin kullanacağı en son metin ve ilerleme (0-100). */
        fun setLatestText(text: String, progress: Int? = null) {
            latestText = text
            latestProgress = progress
        }
    }
}
