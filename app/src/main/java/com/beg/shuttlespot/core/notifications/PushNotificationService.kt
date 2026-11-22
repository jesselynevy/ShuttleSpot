package com.beg.shuttlespot.core.notifications

import android.annotation.SuppressLint
import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class PushNotificationService : FirebaseMessagingService() {
    @Deprecated("Deprecated in Java")
    override fun onNewToken(token: String) {
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
    }

    private fun showNotification(notificationInfo: NotificationBody) {

    }
}