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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    suspend fun notifyRouteAnnouncement(
        id: String? = null,
        routeId: String,
        title: String,
        body: String,
        showStatusBarNotification: Boolean = true,
    )

    /** Whether the passenger wants announcement push notifications (Profile setting). */
    val announcementsEnabled: StateFlow<Boolean> get() = MutableStateFlow(true)

    /** Leaves every route topic and the general topic, e.g. on sign-out. */
    suspend fun clearTopicSubscriptions() {}

    /**
     * True when an announcement push is meant for the signed-in user: a passenger on that route, or a
     * driver assigned to that route who did not write the announcement. Blank [routeId] = general.
     */
    suspend fun shouldShowAnnouncementPush(routeId: String?, announcementId: String? = null): Boolean = true

    /** A driver's assigned route changed (or became known): follow that route's announcement topic. */
    suspend fun updateDriverRoute(routeId: String?) {}

    /** Remembers an announcement written on this phone, so its author is not pushed their own one. */
    fun rememberOwnAnnouncement(announcementId: String) {}

    /** Turns announcement pushes on or off: updates FCM topics and the Supabase subscription. */
    suspend fun setAnnouncementsEnabled(enabled: Boolean) {}
}

@Singleton
class RoomNotificationRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ShuttleSpotDao,
    private val remoteDataSource: NotificationRemoteDataSource,
) : NotificationRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _announcementsEnabled = MutableStateFlow(prefs.getBoolean(KEY_ANNOUNCEMENTS_ENABLED, true))
    override val announcementsEnabled: StateFlow<Boolean> = _announcementsEnabled.asStateFlow()

    override suspend fun setAnnouncementsEnabled(enabled: Boolean) {
        _announcementsEnabled.value = enabled
        prefs.edit().putBoolean(KEY_ANNOUNCEMENTS_ENABLED, enabled).apply()
        val profileId = dao.observeSession().firstOrNull()?.profileId
        val routeId = profileId?.let { dao.observeSelection(it).firstOrNull()?.routeId }
        applyTopicSubscriptions(routeId)
        syncTokenWithActiveSession()
    }

    /** Subscribes to (or leaves) the route topic and the general announcements topic. */
    private suspend fun applyTopicSubscriptions(routeId: String?) {
        runCatching {
            val fcm = FirebaseMessaging.getInstance()
            val routeUuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId) ?: routeId
            val topics = listOfNotNull(GENERAL_TOPIC, routeUuid?.takeIf { it.isNotBlank() }?.let { "route_$it" })
            topics.forEach { topic ->
                if (_announcementsEnabled.value) fcm.subscribeToTopic(topic).await()
                else fcm.unsubscribeFromTopic(topic).await()
            }
            // Leave every other route's topic, so a phone used by another passenger earlier
            // (or an old route choice) does not keep receiving that route's announcements.
            SupabaseUuidMapper.ROUTE_CATALOG.keys
                .filter { it != routeUuid }
                .forEach { fcm.unsubscribeFromTopic("route_$it").await() }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e("NotificationRepo", "Failed to update topic subscriptions", it)
        }
    }

    override suspend fun clearTopicSubscriptions() {
        runCatching {
            val fcm = FirebaseMessaging.getInstance()
            fcm.unsubscribeFromTopic(GENERAL_TOPIC).await()
            SupabaseUuidMapper.ROUTE_CATALOG.keys.forEach { fcm.unsubscribeFromTopic("route_$it").await() }
            lastSyncedKey = null
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e("NotificationRepo", "Failed to clear topic subscriptions", it)
        }
    }

    override suspend fun shouldShowAnnouncementPush(routeId: String?, announcementId: String?): Boolean {
        val session = dao.observeSession().firstOrNull() ?: return false
        val isDriver = session.role.equals(UserRole.DRIVER.name, ignoreCase = true)
        // A driver is not pushed an announcement they wrote themselves.
        if (isDriver && announcementId != null && announcementId in ownAnnouncementIds()) return false
        val target = SupabaseUuidMapper.toRemoteRouteUuid(routeId) ?: return routeId.isNullOrBlank()
        val myRoute = if (isDriver) prefs.getString(driverRouteKey(session.profileId), null)
        else dao.observeSelection(session.profileId).firstOrNull()?.routeId
        return target == SupabaseUuidMapper.toRemoteRouteUuid(myRoute)
    }

    override suspend fun updateDriverRoute(routeId: String?) {
        val session = dao.observeSession().firstOrNull() ?: return
        if (!session.role.equals(UserRole.DRIVER.name, ignoreCase = true)) return
        val uuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId) ?: return
        prefs.edit().putString(driverRouteKey(session.profileId), uuid).apply()
        // Follows the new route's topic and leaves every other route's (also after a route change).
        applyTopicSubscriptions(uuid)
        syncTokenWithActiveSession()
    }

    override fun rememberOwnAnnouncement(announcementId: String) {
        val ids = (ownAnnouncementIds() + announcementId).toList().takeLast(50)
        prefs.edit().putStringSet(KEY_OWN_ANNOUNCEMENTS, ids.toSet()).apply()
    }

    private fun ownAnnouncementIds(): Set<String> = prefs.getStringSet(KEY_OWN_ANNOUNCEMENTS, emptySet()).orEmpty()

    private fun driverRouteKey(profileId: String) = "driver_route_$profileId"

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
            if (!newUuid.isNullOrBlank() && _announcementsEnabled.value) {
                val newTopic = "route_$newUuid"
                fcm.subscribeToTopic(newTopic).await()
                fcm.subscribeToTopic(GENERAL_TOPIC).await()
                Log.d("NotificationRepo", "Subscribed to topic: $newTopic")
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e("NotificationRepo", "Failed to update route topic subscription", it)
        }
    }

    /** Serialises token syncs and remembers the last one sent, so identical syncs are skipped. */
    private val syncMutex = Mutex()
    @Volatile private var lastSyncedKey: String? = null

    override suspend fun syncTokenWithActiveSession(fcmToken: String?, profileIdOverride: String?) {
        syncMutex.withLock { syncTokenLocked(fcmToken, profileIdOverride) }
    }

    private suspend fun syncTokenLocked(fcmToken: String?, profileIdOverride: String?) {
        runCatching {
            val token = fcmToken ?: FirebaseMessaging.getInstance().token.await()
            val session = dao.observeSession().firstOrNull()
            val profileId = profileIdOverride ?: session?.profileId

            if (profileId.isNullOrBlank()) {
                Log.w("NotificationRepo", "Skipping FCM token sync: no active user profile ID")
                return@runCatching
            }

            val primarySelection = dao.observeSelection(profileId).firstOrNull()
            // A passenger's route is the chosen one; a driver's is the assigned trip's route.
            val activeRouteId = primarySelection?.routeId ?: prefs.getString(driverRouteKey(profileId), null)
            // Re-apply topics on every sync so a fresh install or new sign-in is subscribed again.
            if (activeRouteId != null) applyTopicSubscriptions(activeRouteId)
            // No route means no route subscription (never default to another route).
            val rawRouteId = activeRouteId
            val routeId = SupabaseUuidMapper.toRemoteRouteUuid(rawRouteId) ?: rawRouteId

            val subscriptionDto = RemoteNotificationSubscriptionDto(
                profileId = profileId,
                routeId = routeId,
                fcmToken = token,
                preferences = if (_announcementsEnabled.value) "all" else "none",
            )
            // Several screens ask for a sync at start-up; send it only when something changed.
            val key = "$profileId|$routeId|$token|${subscriptionDto.preferences}"
            if (key == lastSyncedKey) return@runCatching
            remoteDataSource.upsertNotificationSubscription(subscriptionDto)
            lastSyncedKey = key
            Log.d("NotificationRepo", "Synced FCM token and route subscription to Supabase for $profileId")
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e("NotificationRepo", "Failed to get/sync FCM token", it)
        }
    }

    override suspend fun notifyRouteAnnouncement(
        id: String?,
        routeId: String,
        title: String,
        body: String,
        showStatusBarNotification: Boolean,
    ) {
        if (!_announcementsEnabled.value) return
        runCatching {
            val session = dao.observeSession().firstOrNull()
            val profileId = session?.profileId
            if (profileId.isNullOrBlank()) {
                Log.w("NotificationRepo", "No signed-in user; skipping announcement notification")
                return@runCatching
            }

            val notificationId = id ?: UUID.randomUUID().toString()

            // Check if this notification has already been created for this profile to prevent duplicates
            val existing = dao.getNotificationById(profileId, notificationId)
            if (existing != null) {
                Log.d("NotificationRepo", "Notification $notificationId already processed for $profileId")
                return@runCatching
            }

            val targetRouteUuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId)
            val primarySelection = dao.observeSelection(profileId).firstOrNull()
            val userRouteUuid = SupabaseUuidMapper.toRemoteRouteUuid(primarySelection?.routeId)

            val isDriver = session.role.equals(UserRole.DRIVER.name, ignoreCase = true)

            // Send notification if target route matches passenger's selected route, or is a global announcement.
            // Authors (drivers) do not receive self-push notifications.
            if ((targetRouteUuid == null || targetRouteUuid == userRouteUuid) && !isDriver) {
                val routeName = SupabaseUuidMapper.getRouteName(routeId)
                val notificationTitle = "Pengumuman $routeName: $title"

                // 1. Show Android Status Bar Push Notification if requested
                if (showStatusBarNotification) {
                    NotificationBuilder(context).showNotification(
                        title = notificationTitle,
                        body = body,
                        target = NotificationTarget.ANNOUNCEMENT,
                    )
                }

                // 2. Persist to local Room DB for NotificationsTab using the EXACT announcement ID
                val entity = CachedNotificationEntity(
                    id = notificationId,
                    profileId = profileId,
                    title = notificationTitle,
                    body = body,
                    target = NotificationTarget.ANNOUNCEMENT.name,
                    createdAtEpochMillis = System.currentTimeMillis(),
                    isRead = false,
                )
                dao.upsertNotifications(listOf(entity))
                Log.d("NotificationRepo", "Notified and persisted announcement push $notificationId for route $routeId")
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e("NotificationRepo", "Failed to notify route announcement", it)
        }
    }

    private companion object {
        const val PREFS_NAME = "shuttlespot_prefs"
        const val KEY_ANNOUNCEMENTS_ENABLED = "announcement_push_enabled"
        const val KEY_OWN_ANNOUNCEMENTS = "own_announcement_ids"
        /** Topic used by the send-announcement-push function for announcements without a route. */
        const val GENERAL_TOPIC = "announcements_all"
    }

    private fun CachedNotificationEntity.toDomain() = AppNotification(
        id, profileId, title, body, NotificationTarget.valueOf(target), createdAtEpochMillis, isRead,
    )
}
