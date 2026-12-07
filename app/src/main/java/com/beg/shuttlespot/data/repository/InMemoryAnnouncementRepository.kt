package com.beg.shuttlespot.data.repository

import android.util.Log
import com.beg.shuttlespot.core.config.SupabaseConfig
import com.beg.shuttlespot.core.model.Announcement
import com.beg.shuttlespot.core.model.AnnouncementTag
import com.beg.shuttlespot.core.model.AnnouncementTagKind
import com.beg.shuttlespot.data.remote.SupabaseUuidMapper
import com.beg.shuttlespot.data.remote.notifications.NotificationRemoteDataSource
import com.beg.shuttlespot.data.remote.notifications.RemoteAnnouncementDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Repository pengumuman. Dimulai kosong agar pengumuman berasal dari driver / Supabase secara nyata. */
@Singleton
class InMemoryAnnouncementRepository @Inject constructor(
    private val remoteDataSource: NotificationRemoteDataSource,
    private val notificationRepository: NotificationRepository,
) : AnnouncementRepository {

    private val announcements = MutableStateFlow<List<Announcement>>(emptyList())

    override fun observeAnnouncements(): Flow<List<Announcement>> = announcements.asStateFlow()

    override suspend fun publishAnnouncement(
        authorId: String,
        routeId: String,
        title: String,
        body: String,
    ) {
        val newAnnouncement = Announcement(
            id = UUID.randomUUID().toString(),
            sender = "Driver",
            title = title,
            message = body,
            postedAtEpochMillis = System.currentTimeMillis(),
            tags = listOf(
                AnnouncementTag("Rute $routeId", AnnouncementTagKind.Route),
                AnnouncementTag("Penting", AnnouncementTagKind.General),
            ),
            isRead = false,
        )
        announcements.value = listOf(newAnnouncement) + announcements.value

        notificationRepository.notifyRouteAnnouncement(
            routeId = routeId,
            title = title,
            body = body,
        )

        if (SupabaseConfig.isConfigured) {
            runCatching {
                remoteDataSource.publishAnnouncement(
                    RemoteAnnouncementDto(
                        id = newAnnouncement.id,
                        authorId = SupabaseUuidMapper.toValidProfileUuidOrFallback(authorId),
                        routeId = SupabaseUuidMapper.toRemoteRouteUuid(routeId),
                        title = title,
                        body = body,
                    ),
                )
            }.onFailure {
                Log.e("AnnouncementRepo", "Failed to publish announcement to Supabase", it)
            }
        }
    }
}
