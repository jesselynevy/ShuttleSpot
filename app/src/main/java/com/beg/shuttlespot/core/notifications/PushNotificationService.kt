package com.beg.shuttlespot.core.notifications

import android.util.Log
import com.beg.shuttlespot.core.model.NotificationTarget
import com.beg.shuttlespot.data.local.CachedNotificationEntity
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.repository.NotificationRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@AndroidEntryPoint
class PushNotificationService : FirebaseMessagingService() {

    @Inject
    lateinit var notificationRepository: NotificationRepository

    @Inject
    lateinit var dao: ShuttleSpotDao

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Deprecated("Deprecated in Java")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("PushNotificationService", "New FCM Token received: $token")
        serviceScope.launch {
            runCatching {
                notificationRepository.syncTokenWithActiveSession(token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        Log.d("PushNotificationService", "FCM Message received: ${message.data}")

        val title = message.notification?.title
            ?: message.data["title"]
            ?: "Notifikasi ShuttleSpot"

        val body = message.notification?.body
            ?: message.data["body"]
            ?: "Ada pembaruan mengenai perjalanan bus Anda."

        val targetStr = message.data["target"] ?: "NONE"
        val target = runCatching { NotificationTarget.valueOf(targetStr) }.getOrDefault(NotificationTarget.NONE)

        val notificationId = message.messageId ?: UUID.randomUUID().toString()

        // 1. Show Android System Status Bar Notification
        NotificationBuilder(applicationContext).showNotification(
            title = title,
            body = body,
            target = target,
        )

        // 2. Persist to Room Database so it displays in NotificationsTab offline
        serviceScope.launch {
            val session = dao.observeSession()
            val profileId = "default_user"

            val entity = CachedNotificationEntity(
                id = notificationId,
                profileId = profileId,
                title = title,
                body = body,
                target = target.name,
                createdAtEpochMillis = System.currentTimeMillis(),
                isRead = false,
            )
            dao.upsertNotifications(listOf(entity))
        }
    }
}
