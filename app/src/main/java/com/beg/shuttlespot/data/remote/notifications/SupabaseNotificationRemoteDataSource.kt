package com.beg.shuttlespot.data.remote.notifications

import android.util.Log
import com.beg.shuttlespot.data.remote.SupabaseUuidMapper
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.CancellationException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

interface NotificationRemoteDataSource {
    suspend fun upsertNotificationSubscription(subscription: RemoteNotificationSubscriptionDto)
    suspend fun publishAnnouncement(announcement: RemoteAnnouncementDto)
    suspend fun fetchAnnouncementsForRoute(routeId: String): List<RemoteAnnouncementDto>
    suspend fun deleteAnnouncement(announcementId: String)
}

@Singleton
class SupabaseNotificationRemoteDataSource @Inject constructor(
    private val clientProvider: Provider<SupabaseClient>,
) : NotificationRemoteDataSource {

    override suspend fun upsertNotificationSubscription(subscription: RemoteNotificationSubscriptionDto) {
        try {
            val client = clientProvider.get()
            val sanitized = subscription.copy(
                profileId = SupabaseUuidMapper.toValidProfileUuidOrFallback(subscription.profileId),
                routeId = SupabaseUuidMapper.toRemoteRouteUuid(subscription.routeId),
            )
            client.from("notification_subscriptions").upsert(sanitized)
            Log.d("NotificationRemote", "FCM token and route subscription updated on Supabase for profile: ${sanitized.profileId}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("NotificationRemote", "Failed to sync notification subscription with Supabase: ${e.message}")
        }
    }

    override suspend fun publishAnnouncement(announcement: RemoteAnnouncementDto) {
        try {
            val client = clientProvider.get()
            val sanitized = announcement.copy(
                authorId = SupabaseUuidMapper.toValidProfileUuidOrFallback(announcement.authorId),
                routeId = SupabaseUuidMapper.toRemoteRouteUuid(announcement.routeId),
            )
            client.from("announcements").insert(sanitized)
            Log.d("NotificationRemote", "Driver published announcement for route: ${sanitized.routeId}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("NotificationRemote", "Failed to publish driver announcement: ${e.message}", e)
            throw e
        }
    }

    override suspend fun fetchAnnouncementsForRoute(routeId: String): List<RemoteAnnouncementDto> {
        return try {
            val client = clientProvider.get()
            val remoteRouteId = SupabaseUuidMapper.toRemoteRouteUuid(routeId)
            client.from("announcements")
                .select {
                    if (remoteRouteId != null) {
                        // This route's announcements plus general ones (no route).
                        filter {
                            or {
                                eq("route_id", remoteRouteId)
                                exact("route_id", null)
                            }
                        }
                    }
                    order("published_at", Order.DESCENDING)
                    limit(50)
                }
                .decodeList<RemoteAnnouncementDto>()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("NotificationRemote", "Failed to fetch announcements for route $routeId: ${e.message}")
            emptyList()
        }
    }

    override suspend fun deleteAnnouncement(announcementId: String) {
        try {
            val client = clientProvider.get()
            val remoteId = SupabaseUuidMapper.toValidUuidOrNull(announcementId) ?: announcementId
            client.from("announcements")
                .delete {
                    filter {
                        eq("id", remoteId)
                    }
                }
            Log.d("NotificationRemote", "Deleted announcement $announcementId from Supabase")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("NotificationRemote", "Failed to delete announcement $announcementId: ${e.message}", e)
            throw e
        }
    }
}
