package com.beg.shuttlespot.core.notifications

import android.content.Context
import androidx.core.app.NotificationCompat

class NotificationBuilder {
    private fun createNotification(context: Context) {
        val builder = NotificationCompat.Builder(context, "")
            .setContentTitle("ShuttleSpot Notification")
    }

    private fun createNotificationChannel() {
    }
}