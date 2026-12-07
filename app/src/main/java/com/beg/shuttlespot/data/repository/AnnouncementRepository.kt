package com.beg.shuttlespot.data.repository

import com.beg.shuttlespot.core.model.Announcement
import kotlinx.coroutines.flow.Flow

interface AnnouncementRepository {
    /** Pengumuman terbaru lebih dulu. */
    fun observeAnnouncements(): Flow<List<Announcement>>

    /** Announcements for one route (plus general ones). Drivers pass their assigned trip's route. */
    fun observeAnnouncementsForRoute(routeId: String): Flow<List<Announcement>> = observeAnnouncements()

    /** Hanya Driver yang dapat membuat dan mempublikasikan pengumuman rute. */
    suspend fun publishAnnouncement(
        authorId: String,
        routeId: String,
        title: String,
        body: String,
    )
}
