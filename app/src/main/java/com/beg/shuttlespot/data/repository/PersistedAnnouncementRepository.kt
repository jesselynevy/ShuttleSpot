package com.beg.shuttlespot.data.repository

import android.content.Context
import android.util.Log
import com.beg.shuttlespot.core.config.SupabaseConfig
import com.beg.shuttlespot.core.model.Announcement
import com.beg.shuttlespot.core.model.AnnouncementTag
import com.beg.shuttlespot.core.model.AnnouncementTagKind
import com.beg.shuttlespot.data.local.CachedAnnouncementEntity
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.remote.SupabaseUuidMapper
import com.beg.shuttlespot.data.remote.notifications.NotificationRemoteDataSource
import com.beg.shuttlespot.data.remote.notifications.RemoteAnnouncementDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class PersistedAnnouncementRepository @Inject constructor(
    @param:ApplicationContext context: Context,
    private val dao: ShuttleSpotDao,
    private val remoteDataSource: NotificationRemoteDataSource,
    private val notificationRepository: NotificationRepository,
) : AnnouncementRepository {

    private val prefs = context.getSharedPreferences("shuttlespot_prefs", Context.MODE_PRIVATE)

    private companion object {
        const val KEY_LAST_SEEN_PREFIX = "announcement_last_seen_"
        const val NOT_SET = -1L
        const val POLL_INTERVAL_MS = 30_000L
        /** Marker for "no route chosen / assigned": only general announcements match. */
        const val NO_ROUTE = ""
    }

    /** App-wide scope so a refresh is not cancelled when a screen or the session flow changes. */
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One refresh at a time, so two screens opening together cannot alert twice. */
    private val refreshMutex = Mutex()

    override fun observeAnnouncements(): Flow<List<Announcement>> =
        // Only react when the user or the route actually changes, not on every session save.
        dao.observeSession()
            .map { (it?.profileId ?: "default_user") to it?.role.equals("DRIVER", ignoreCase = true) }
            .distinctUntilChanged()
            .flatMapLatest { (profileId, isDriver) ->
                if (isDriver) {
                    // A driver's route comes from the assigned trip, so callers use
                    // observeAnnouncementsForRoute. Without a route only general ones show.
                    observeForRoute(NO_ROUTE)
                } else {
                    // A passenger who has not chosen a route yet only sees general announcements.
                    dao.observeSelection(profileId).map { it?.routeId ?: NO_ROUTE }.distinctUntilChanged()
                        .flatMapLatest { selectedRouteId -> observeForRoute(selectedRouteId) }
                }
            }

    override fun observeAnnouncementsForRoute(routeId: String): Flow<List<Announcement>> = observeForRoute(routeId)

    /** Announcements for exactly one route plus general ones, refreshed from Supabase every 30 s. */
    private fun observeForRoute(selectedRouteId: String): Flow<List<Announcement>> =
        combine(
            dao.observeAnnouncements(),
            dao.observeRoutes(),
            pollRemote(selectedRouteId),
        ) { cached, routes, _ ->
            val routeNames = routes.associate { it.id to it.name }
            cached
                .filter { matchesRoute(it.routeId, selectedRouteId) }
                .map { it.toDomain(selectedRouteId, routeNames) }
        }

    /** Emits right away and then every [POLL_INTERVAL_MS], starting a background refresh each time. */
    private fun pollRemote(selectedRouteId: String): Flow<Unit> = flow {
        while (true) {
            refreshScope.launch { refreshFromRemote(selectedRouteId) }
            emit(Unit)
            delay(POLL_INTERVAL_MS)
        }
    }

    /** General announcements, or ones for the passenger's route (local id or Supabase UUID). */
    private fun matchesRoute(routeId: String?, selectedRouteId: String): Boolean {
        if (routeId.isNullOrBlank() || routeId.equals("all", ignoreCase = true)) return true
        if (routeId == selectedRouteId) return true
        val uuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId)
        return uuid != null && uuid == SupabaseUuidMapper.toRemoteRouteUuid(selectedRouteId)
    }

    /** Background sync used by [com.beg.shuttlespot.data.sync.AnnouncementSyncWorker]. */
    suspend fun syncForCurrentPassenger() {
        val session = dao.observeSession().firstOrNull() ?: return
        if (!session.role.equals("PASSENGER", ignoreCase = true)) return
        val routeId = dao.observeSelection(session.profileId).firstOrNull()?.routeId ?: return
        refreshFromRemote(routeId)
    }

    override suspend fun publishAnnouncement(
        authorId: String,
        routeId: String,
        title: String,
        body: String,
    ) {
        // An announcement must belong to a real route. Never fall back to "general", or every
        // passenger would receive it.
        val routeUuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId)
            ?: throw IllegalArgumentException("Rute pengumuman tidak valid.")
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val nowIso = Instant.ofEpochMilli(now).toString()

        // 1. Store in local ROOM database so UI updates immediately
        val cachedEntity = CachedAnnouncementEntity(
            id = id,
            title = title,
            body = body,
            routeId = routeUuid,
            publishedAtEpochMillis = now,
        )
        dao.upsertAnnouncements(listOf(cachedEntity))
        Log.d("AnnouncementRepo", "Saved announcement $id to Room DB for route $routeId")

        // Remember it as our own, so the server push for it is not shown back to this driver.
        notificationRepository.rememberOwnAnnouncement(id)

        // 2. Trigger push notification for users on this route
        notificationRepository.notifyRouteAnnouncement(
            routeId = routeId,
            title = title,
            body = body,
        )

        // 3. Sync with Supabase remote backend
        if (SupabaseConfig.isConfigured) {
            runCatching {
                val dto = RemoteAnnouncementDto(
                    id = id,
                    authorId = SupabaseUuidMapper.toValidProfileUuidOrFallback(authorId),
                    routeId = routeUuid,
                    title = title,
                    body = body,
                    publishedAt = nowIso,
                    createdAt = nowIso,
                )
                remoteDataSource.publishAnnouncement(dto)
                Log.d("AnnouncementRepo", "Successfully published announcement $id to Supabase announcements table")
            }.onFailure { error ->
                if (error is CancellationException) throw error
                Log.e("AnnouncementRepo", "Failed to sync announcement $id to Supabase", error)
            }
        }
    }

    /** Copies the server's announcements for this route (and general ones) into Room. */
    private suspend fun refreshFromRemote(selectedRouteId: String) = refreshMutex.withLock {
        if (!SupabaseConfig.isConfigured) return@withLock
        runCatching {
            val session = dao.observeSession().firstOrNull()
            val profileId = session?.profileId
            val selectedUuid = SupabaseUuidMapper.toRemoteRouteUuid(selectedRouteId)
            val remote = remoteDataSource.fetchAnnouncementsForRoute(selectedRouteId)
            val entities = remote.mapNotNull { dto ->
                val id = dto.id ?: return@mapNotNull null
                val publishedAt = (dto.publishedAt ?: dto.createdAt)
                    ?.let { parseTimestamp(it) }
                    ?: System.currentTimeMillis()

                CachedAnnouncementEntity(
                    id = id,
                    title = dto.title,
                    body = dto.body,
                    // Store under the local route id so observeAnnouncementsForRoute matches it.
                    routeId = when {
                        dto.routeId.isNullOrBlank() -> null
                        dto.routeId == selectedUuid -> selectedRouteId
                        else -> dto.routeId
                    },
                    publishedAtEpochMillis = publishedAt,
                )
            }
            if (entities.isNotEmpty()) dao.upsertAnnouncements(entities)

            if (!profileId.isNullOrBlank() && session.role.equals("PASSENGER", ignoreCase = true)) {
                // Only this passenger's route (and general ones) may alert; never other routes.
                val mine = entities.filter { matchesRoute(it.routeId, selectedRouteId) }
                alertNewAnnouncements(profileId, mine, remote)
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Log.w("AnnouncementRepo", "Failed to refresh announcements from Supabase", error)
        }
    }

    /**
     * Alerts only for announcements published after the last one this passenger has seen.
     * The first sync on a device just records the newest timestamp, so old announcements never pop up.
     * If several arrived while the app was closed, only the newest shows a status-bar notification;
     * the others are added to the Notifications tab quietly.
     */
    private suspend fun alertNewAnnouncements(
        profileId: String,
        entities: List<CachedAnnouncementEntity>,
        remote: List<RemoteAnnouncementDto>,
    ) {
        val key = KEY_LAST_SEEN_PREFIX + profileId
        val lastSeen = prefs.getLong(key, NOT_SET)
        val newestPublishedAt = entities.maxOfOrNull { it.publishedAtEpochMillis }

        if (lastSeen == NOT_SET) {
            prefs.edit().putLong(key, newestPublishedAt ?: System.currentTimeMillis()).apply()
            return
        }

        val fresh = entities
            .filter { it.publishedAtEpochMillis > lastSeen }
            .sortedByDescending { it.publishedAtEpochMillis }
        fresh.forEachIndexed { index, entity ->
            val dto = remote.firstOrNull { it.id == entity.id }
            notificationRepository.notifyRouteAnnouncement(
                // Same id as the announcement, so a push for it (or a later sync) is not shown twice.
                id = entity.id,
                routeId = dto?.routeId ?: entity.routeId.orEmpty(),
                title = entity.title,
                body = entity.body,
                showStatusBarNotification = index == 0,
            )
        }
        if (newestPublishedAt != null && newestPublishedAt > lastSeen) {
            prefs.edit().putLong(key, newestPublishedAt).apply()
        }
    }

    // Supabase returns timestamps like 2026-12-07T04:00:00.123+00:00.
    private fun parseTimestamp(value: String): Long? =
        runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()

    /** Readable route label for a chip: cached route name, then the known catalogue, never a raw UUID. */
    private fun routeLabel(routeId: String?, routeNames: Map<String, String>): String {
        if (routeId.isNullOrBlank()) return "Umum"
        val uuid = SupabaseUuidMapper.toRemoteRouteUuid(routeId)
        return routeNames[routeId]
            ?: uuid?.let { routeNames[it] }
            ?: uuid?.let { SupabaseUuidMapper.ROUTE_CATALOG[it] }
            ?: "Rute lain"
    }

    private fun CachedAnnouncementEntity.toDomain(
        selectedRouteId: String,
        routeNames: Map<String, String>,
    ) = Announcement(
        id = id,
        sender = "Driver",
        title = title,
        message = body,
        postedAtEpochMillis = publishedAtEpochMillis,
        tags = listOf(
            AnnouncementTag(
                routeLabel(routeId, routeNames),
                // Blue chip for the passenger's own route, green/purple for others.
                if (!routeId.isNullOrBlank() && matchesRoute(routeId, selectedRouteId)) AnnouncementTagKind.MainRoute else AnnouncementTagKind.Route,
            ),
            AnnouncementTag("Penting", AnnouncementTagKind.General),
        ),
        isRead = false,
    )
}
