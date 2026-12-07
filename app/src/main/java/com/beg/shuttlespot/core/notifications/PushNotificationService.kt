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
import kotlinx.coroutines.flow.firstOrNull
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

        // Respect the Profile setting in case a push arrives before the topic change takes effect.
        if (target == NotificationTarget.ANNOUNCEMENT && !notificationRepository.announcementsEnabled.value) return

        val notificationId = message.messageId ?: UUID.randomUUID().toString()

        serviceScope.launch {
            // Last safety check: an announcement for another route is never shown.
            if (target == NotificationTarget.ANNOUNCEMENT &&
                !notificationRepository.shouldShowAnnouncementPush(message.data["route_id"], message.data["announcement_id"])
            ) {
                Log.d("PushNotificationService", "Ignored announcement push for another route")
                return@launch
            }

            // 1. Show Android System Status Bar Notification
            NotificationBuilder(applicationContext).showNotification(
                title = title,
                body = body,
                target = target,
                announcementId = message.data["announcement_id"],
            )

            // 2. Persist to Room Database so it displays in NotificationsTab offline
            // Save under the signed-in user's id so it shows in their Notifications tab.
            val profileId = dao.observeSession().firstOrNull()?.profileId
            if (profileId.isNullOrBlank()) {
                Log.w("PushNotificationService", "No signed-in user; notification not saved to inbox")
                return@launch
            }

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
