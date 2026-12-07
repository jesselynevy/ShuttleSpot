package com.beg.shuttlespot.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.beg.shuttlespot.MainActivity
import com.beg.shuttlespot.R
import com.beg.shuttlespot.core.model.NotificationTarget

class NotificationBuilder(private val context: Context) {

    companion object {
        const val CHANNEL_ID_ALERTS = "shuttlespot_alerts_channel"
        const val CHANNEL_NAME_ALERTS = "ShuttleSpot Alerts & Announcements"

        /** Intent extras read by MainActivity to open the matching screen on tap. */
        const val EXTRA_TARGET = "notification_target"
        const val EXTRA_ANNOUNCEMENT_ID = "notification_announcement_id"
    }

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID_ALERTS,
                CHANNEL_NAME_ALERTS,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Notifikasi rute bus, kedatangan halte, dan pengumuman kampus"
                enableVibration(true)
            }
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun showNotification(
        id: Int = System.currentTimeMillis().toInt(),
        title: String,
        body: String,
        target: NotificationTarget = NotificationTarget.NONE,
        announcementId: String? = null,
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TARGET, target.name)
            announcementId?.let { putExtra(EXTRA_ANNOUNCEMENT_ID, it) }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
            .setSmallIcon(R.mipmap.shuttle_spot_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(id, builder.build())
    }
}
