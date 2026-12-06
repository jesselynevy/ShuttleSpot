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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.Instant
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
                dao.observeAnnouncementsForRoute(selectedRouteId).map { cached ->
                    cached.map { it.toDomain() }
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

    private fun CachedAnnouncementEntity.toDomain() = Announcement(
        id = id,
        sender = "Driver",
        title = title,
        message = body,
        postedAtEpochMillis = publishedAtEpochMillis,
        tags = listOf(
            AnnouncementTag(if (routeId.isNullOrBlank()) "Umum" else "Rute $routeId", AnnouncementTagKind.Route),
            AnnouncementTag("Penting", AnnouncementTagKind.General),
        ),
        isRead = false,
    )
}
