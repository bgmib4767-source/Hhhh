package com.example.service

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
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Foreground service of type microphone for optional Background Mode.
 * Started ONLY while the app is visible, provides notification with Talk and Stop buttons.
 */
class JarvisForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            sendBroadcast(Intent(ACTION_BROADCAST_STOP).setPackage(packageName))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val talkIntent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_LISTEN
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val talkPending = PendingIntent.getActivity(
            this,
            101,
            talkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, JarvisForegroundService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("JARVIS is listening")
            .setContentText("Background mode active · Uses more battery")
            .setContentIntent(talkPending)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_btn_speak_now, "Talk", talkPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "jarvis_bg_listening"
        const val NOTIFICATION_ID = 4201
        const val ACTION_STOP_SERVICE = "com.aistudio.jarvis.ACTION_STOP_SERVICE"
        const val ACTION_BROADCAST_STOP = "com.aistudio.jarvis.ACTION_BG_STOPPED"

        fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, JarvisForegroundService::class.java)
                context.startForegroundService(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, JarvisForegroundService::class.java))
            }
        }
    }
}
