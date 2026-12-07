package com.beg.shuttlespot.data.repository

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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
    private val dao: ShuttleSpotDao,
    private val remoteDataSource: NotificationRemoteDataSource,
    private val notificationRepository: NotificationRepository,
) : AnnouncementRepository {

    override fun observeAnnouncements(): Flow<List<Announcement>> =
        dao.observeSession().flatMapLatest { session ->
            val profileId = session?.profileId ?: "default_user"
            dao.observeSelection(profileId).flatMapLatest { selection ->
                val selectedRouteId = selection?.routeId ?: "bsd"
                combine(
                    dao.observeAnnouncementsForRoute(selectedRouteId)
                        // Pull the latest announcements from Supabase each time the list is opened.
                        .onStart { refreshFromRemote(selectedRouteId) },
                    dao.observeRoutes(),
                ) { cached, routes ->
                    val routeNames = routes.associate { it.id to it.name }
                    cached.map { it.toDomain(selectedRouteId, routeNames) }
                }
            }
        }

    override suspend fun publishAnnouncement(
        authorId: String,
        routeId: String,
        title: String,
        body: String,
    ) {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val nowIso = Instant.ofEpochMilli(now).toString()

        // 1. Store in local ROOM database so UI updates immediately
        val cachedEntity = CachedAnnouncementEntity(
            id = id,
            title = title,
            body = body,
            routeId = routeId,
            publishedAtEpochMillis = now,
        )
        dao.upsertAnnouncements(listOf(cachedEntity))
        Log.d("AnnouncementRepo", "Saved announcement $id to Room DB for route $routeId")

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
                    routeId = SupabaseUuidMapper.toRemoteRouteUuid(routeId),
                    title = title,
                    body = body,
                    publishedAt = nowIso,
                    createdAt = nowIso,
                )
                remoteDataSource.publishAnnouncement(dto)
                Log.d("AnnouncementRepo", "Successfully published announcement $id to Supabase announcements table")
            }.onFailure { error ->
                Log.e("AnnouncementRepo", "Failed to sync announcement $id to Supabase", error)
            }
        }
    }

    /** Copies the server's announcements for this route (and general ones) into Room. */
    private suspend fun refreshFromRemote(selectedRouteId: String) {
        if (!SupabaseConfig.isConfigured) return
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

                // If passenger hasn't received a push notification for this remote announcement yet, notify them now.
                if (!profileId.isNullOrBlank() && session.role.equals("PASSENGER", ignoreCase = true)) {
                    val existingNotification = dao.getNotificationById(profileId, id)
                    if (existingNotification == null) {
                        notificationRepository.notifyRouteAnnouncement(
                            routeId = dto.routeId ?: selectedRouteId,
                            title = dto.title,
                            body = dto.body,
                        )
                    }
                }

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
        }.onFailure { error ->
            Log.w("AnnouncementRepo", "Failed to refresh announcements from Supabase", error)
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
                if (routeId == selectedRouteId) AnnouncementTagKind.MainRoute else AnnouncementTagKind.Route,
            ),
            AnnouncementTag("Penting", AnnouncementTagKind.General),
        ),
        isRead = false,
    )
}
