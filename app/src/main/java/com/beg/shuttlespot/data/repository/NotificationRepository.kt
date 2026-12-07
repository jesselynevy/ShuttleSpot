package com.beg.shuttlespot.data.repository

import android.content.Context
import android.util.Log
import com.beg.shuttlespot.core.model.AppNotification
import com.beg.shuttlespot.core.model.NotificationTarget
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.notifications.NotificationBuilder
import com.beg.shuttlespot.data.local.CachedNotificationEntity
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.remote.SupabaseUuidMapper
import com.beg.shuttlespot.data.remote.notifications.NotificationRemoteDataSource
import com.beg.shuttlespot.data.remote.notifications.RemoteNotificationSubscriptionDto
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface NotificationRepository {
    fun observeNotifications(profileId: String): Flow<List<AppNotification>>
    suspend fun markRead(id: String)
    suspend fun clear(profileId: String)
    suspend fun updateRouteTopicSubscription(oldRouteId: String?, newRouteId: String)
    suspend fun syncTokenWithActiveSession(fcmToken: String? = null, profileIdOverride: String? = null)
    suspend fun notifyRouteAnnouncement(routeId: String, title: String, body: String)
}

@Singleton
class RoomNotificationRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ShuttleSpotDao,
    private val remoteDataSource: NotificationRemoteDataSource,
) : NotificationRepository {

    override fun observeNotifications(profileId: String): Flow<List<AppNotification>> =
        dao.observeNotifications(profileId).map { cached ->
            cached.map { it.toDomain() }
        }

    override suspend fun markRead(id: String) = dao.markNotificationRead(id)

    override suspend fun clear(profileId: String) = dao.clearNotifications(profileId)

    override suspend fun updateRouteTopicSubscription(oldRouteId: String?, newRouteId: String) {
        runCatching {
            val fcm = FirebaseMessaging.getInstance()
            val oldUuid = SupabaseUuidMapper.toRemoteRouteUuid(oldRouteId) ?: oldRouteId
            val newUuid = SupabaseUuidMapper.toRemoteRouteUuid(newRouteId) ?: newRouteId

            if (!oldUuid.isNullOrBlank() && oldUuid != newUuid) {
                val oldTopic = "route_$oldUuid"
                fcm.unsubscribeFromTopic(oldTopic).await()
                Log.d("NotificationRepo", "Unsubscribed from topic: $oldTopic")
            }
            if (!newUuid.isNullOrBlank()) {
                val newTopic = "route_$newUuid"
                fcm.subscribeToTopic(newTopic).await()
                Log.d("NotificationRepo", "Subscribed to topic: $newTopic")
            }
        }.onFailure {
            Log.e("NotificationRepo", "Failed to update route topic subscription", it)
        }
    }

    override suspend fun syncTokenWithActiveSession(fcmToken: String?, profileIdOverride: String?) {
        runCatching {
            val token = fcmToken ?: FirebaseMessaging.getInstance().token.await()
            val session = dao.observeSession().firstOrNull()
            val profileId = profileIdOverride ?: session?.profileId

            if (profileId.isNullOrBlank()) {
                Log.w("NotificationRepo", "Skipping FCM token sync: no active user profile ID")
                return@runCatching
            }

            val primarySelection = dao.observeSelection(profileId).firstOrNull()
            val rawRouteId = primarySelection?.routeId ?: "10000000-0000-0000-0000-000000000001"
            val routeId = SupabaseUuidMapper.toRemoteRouteUuid(rawRouteId) ?: rawRouteId

            val subscriptionDto = RemoteNotificationSubscriptionDto(
                profileId = profileId,
                routeId = routeId,
                fcmToken = token,
                preferences = "all",
            )
            remoteDataSource.upsertNotificationSubscription(subscriptionDto)
            Log.d("NotificationRepo", "Synced FCM token and route subscription to Supabase for $profileId: $token")
        }.onFailure {
            Log.e("NotificationRepo", "Failed to get/sync FCM token", it)
        }
    }

    override suspend fun notifyRouteAnnouncement(routeId: String, title: String, body: String) {
        runCatching {
            val session = dao.observeSession().firstOrNull()
            val profileId = session?.profileId ?: "default_user"
            val targetRouteUuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId)

            val primarySelection = dao.observeSelection(profileId).firstOrNull()
            val userRouteUuid = SupabaseUuidMapper.toRemoteRouteUuid(primarySelection?.routeId)

            val isDriver = session?.role.equals(UserRole.DRIVER.name, ignoreCase = true)

            // Send notification if target route matches user's route, or is a global announcement, or caller is driver
            if (targetRouteUuid == null || targetRouteUuid == userRouteUuid || isDriver) {
                val routeName = SupabaseUuidMapper.getRouteName(routeId)
                val notificationTitle = "Pengumuman $routeName: $title"

                // 1. Show Android Status Bar Push Notification
                NotificationBuilder(context).showNotification(
                    title = notificationTitle,
                    body = body,
                    target = NotificationTarget.ANNOUNCEMENT,
                )

                // 2. Persist to local Room DB for NotificationsTab
                val entity = CachedNotificationEntity(
                    id = UUID.randomUUID().toString(),
                    profileId = profileId,
                    title = notificationTitle,
                    body = body,
                    target = NotificationTarget.ANNOUNCEMENT.name,
                    createdAtEpochMillis = System.currentTimeMillis(),
                    isRead = false,
                )
                dao.upsertNotifications(listOf(entity))
                Log.d("NotificationRepo", "Notified and persisted announcement push for route $routeId")
            }
        }.onFailure {
            Log.e("NotificationRepo", "Failed to notify route announcement", it)
        }
    }

    private fun CachedNotificationEntity.toDomain() = AppNotification(
        id, profileId, title, body, NotificationTarget.valueOf(target), createdAtEpochMillis, isRead,
    )
}
