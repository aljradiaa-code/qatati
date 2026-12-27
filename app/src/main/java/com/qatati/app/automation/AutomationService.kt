package com.qatati.app.automation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.qatati.app.R

/**
 * Lightweight foreground service that keeps the Qatati process alive so the notification
 * listener and accessibility service can capture customer requests and complete automatic
 * WhatsApp sends even when the app UI is closed or swiped away.
 */
class AutomationService : Service() {

    companion object {
        const val CHANNEL_ID = "qatati_automation"
        const val NOTIFICATION_ID = 1042

        fun start(context: Context) {
            try {
                val intent = Intent(context.applicationContext, AutomationService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
            } catch (_: Exception) {
                // Never crash the app if the OS refuses to start the service (e.g. background limits)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("قطعتي يعمل في الخلفية")
            .setContentText("يلتقط طلبات قطع الغيار من واتساب ويرسل استفسارات التجار تلقائياً")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            stopSelf()
            return
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Retry any queued automatic messages whenever the service (re)starts.
        try {
            SendCoordinator.dispatchPending(applicationContext)
        } catch (_: Exception) {
            // ignore
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "التشغيل في الخلفية",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "إشعار دائم خفيف يبقي التقاط طلبات واتساب والإرسال التلقائي نشطاً"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}
