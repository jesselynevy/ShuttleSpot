package com.beg.shuttlespot.data.repository

// Overview: Defines room passenger trip repository for the data repository area of ShuttleSpot.

// Dependencies used by this file.
import com.beg.shuttlespot.BuildConfig
import com.beg.shuttlespot.core.model.ActiveTripSnapshot
import com.beg.shuttlespot.core.model.BoardingIntent
import com.beg.shuttlespot.core.model.BoardingIntentStatus
import com.beg.shuttlespot.core.model.EtaEstimate
import com.beg.shuttlespot.core.model.GeoPoint
import com.beg.shuttlespot.core.model.LiveLocation
import com.beg.shuttlespot.core.model.TripStatus
import com.beg.shuttlespot.data.local.CachedBoardingIntentEntity
import com.beg.shuttlespot.data.local.OutboxEntity
import com.beg.shuttlespot.data.local.OutboxOperation
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.local.TripSnapshotEntity
import com.beg.shuttlespot.data.sync.OutboxSyncTrigger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Local-first passenger trip state. A static demo snapshot seeds Room until realtime is connected. */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
// Defines the room passenger trip repository type.
class RoomPassengerTripRepository @Inject constructor(
    private val dao: ShuttleSpotDao,
    private val sessions: SessionRepository,
    private val outboxSyncTrigger: OutboxSyncTrigger = OutboxSyncTrigger {},
) : PassengerTripRepository {
    // Implements framework behavior for observe active trip.
    override fun observeActiveTrip(routeId: String): Flow<ActiveTripSnapshot?> =
        dao.observeTripSnapshot(routeId)
            .onStart { ensureDemoSnapshot(routeId) }
            .map { it?.toDomain() }

    // Implements framework behavior for observe boarding intent.
    override fun observeBoardingIntent(tripId: String, stopId: String): Flow<BoardingIntent?> =
        sessions.observeSession().flatMapLatest { session ->
            if (session == null) flowOf(null)
            else dao.observeBoardingIntent(session.profileId, tripId, stopId).map { it?.toDomain() }
        }

    // Implements framework behavior for submit boarding intent.
    override suspend fun submitBoardingIntent(tripId: String, stopId: String, idempotencyKey: String): BoardingIntent {
        val profileId = requireNotNull(sessions.observeSession().first()?.profileId) { "Sesi diperlukan untuk konfirmasi." }
        val existing = dao.getBoardingIntent(profileId, tripId, stopId)
        if (existing != null) return existing.toDomain()

        val now = System.currentTimeMillis()
        val intent = CachedBoardingIntentEntity(
            profileId = profileId,
            tripId = tripId,
            stopId = stopId,
            status = BoardingIntentStatus.PENDING_SYNC.name,
            idempotencyKey = idempotencyKey,
            updatedAtEpochMillis = now,
        )
        dao.upsertBoardingIntent(intent)
        dao.enqueue(
            OutboxEntity(
                idempotencyKey = idempotencyKey,
                operationType = OutboxOperation.SUBMIT_BOARDING_INTENT.name,
                payload = JSONObject()
                    .put("profileId", profileId)
                    .put("tripId", tripId)
                    .put("stopId", stopId)
                    .toString(),
                createdAtEpochMillis = now,
            )
        )
        if (!BuildConfig.USE_DEMO_DATA) outboxSyncTrigger.enqueue()
        return intent.toDomain()
    }

    // Implements framework behavior for cancel boarding intent.
    override suspend fun cancelBoardingIntent(tripId: String, stopId: String) {
        val profileId = requireNotNull(sessions.observeSession().first()?.profileId) { "Sesi diperlukan untuk membatalkan konfirmasi." }
        val existing = dao.getBoardingIntent(profileId, tripId, stopId) ?: return
        val cancelled = existing.copy(status = BoardingIntentStatus.CANCELLED.name, updatedAtEpochMillis = System.currentTimeMillis())
        dao.upsertBoardingIntent(cancelled)
        dao.enqueue(
            OutboxEntity(
                idempotencyKey = "${existing.idempotencyKey}:cancel",
                operationType = OutboxOperation.CANCEL_BOARDING_INTENT.name,
                payload = JSONObject().put("profileId", profileId).put("tripId", tripId).put("stopId", stopId).toString(),
                createdAtEpochMillis = cancelled.updatedAtEpochMillis,
            )
        )
        if (!BuildConfig.USE_DEMO_DATA) outboxSyncTrigger.enqueue()
    }

    // Handles the ensure demo snapshot responsibility.
    private suspend fun ensureDemoSnapshot(routeId: String) {
        if (!BuildConfig.USE_DEMO_DATA) return
        if (dao.observeTripSnapshot(routeId).first() != null) return

        val stops = dao.observeStops(routeId).first().sortedBy { it.sequence }
        val routeStops = stops.mapNotNull { stop ->
            val latitude = stop.latitude ?: return@mapNotNull null
            val longitude = stop.longitude ?: return@mapNotNull null
            stop to GeoPoint(latitude, longitude)
        }
        if (routeStops.size < 2) return

        val cachedPath = dao.observeRoutePoints(routeId).first()
            .sortedBy { it.sequence }
            .map { GeoPoint(it.latitude, it.longitude) }
        val routePath = cachedPath.takeIf { it.size >= 2 }
            ?: routeStops.map { it.second }
        if (routePath.size < 2) return

        val cumulativeMeters = RoutePaths.cumulativeMeters(routePath)
        val previousStop = routeStops[0]
        val nextStop = routeStops[1]
        val previousProgress = RoutePaths.progressNear(routePath, cumulativeMeters, previousStop.second)
        val nextProgress = RoutePaths.progressNear(routePath, cumulativeMeters, nextStop.second)
        val tripProgress = ((previousProgress + nextProgress) / 2f).coerceIn(0f, 1f)
        val location = RoutePaths.pointAt(routePath, cumulativeMeters, tripProgress)
        val now = System.currentTimeMillis()
        dao.upsertTripSnapshot(
            TripSnapshotEntity(
                tripId = demoTripId(routeId),
                routeId = routeId,
                vehicleLabel = "Demo shuttle",
                status = TripStatus.EN_ROUTE.name,
                progress = 0.5f,
                previousStopName = previousStop.first.name,
                nextStopName = nextStop.first.name,
                etaMinutes = 3,
                latitude = location.latitude,
                longitude = location.longitude,
                capturedAtEpochMillis = now,
                updatedAtEpochMillis = now,
            )
        )
    }

    // Handles the cached boarding intent entity responsibility.
    private fun CachedBoardingIntentEntity.toDomain() = BoardingIntent(
        tripId, stopId, BoardingIntentStatus.valueOf(status), idempotencyKey,
    )

    // Handles the trip snapshot entity responsibility.
    private fun TripSnapshotEntity.toDomain() = ActiveTripSnapshot(
        tripId = tripId,
        routeId = routeId,
        vehicleLabel = vehicleLabel,
        status = TripStatus.valueOf(status),
        progress = progress,
        previousStopName = previousStopName,
        nextStopName = nextStopName,
        eta = EtaEstimate(etaMinutes, isStale = updatedAtEpochMillis < System.currentTimeMillis() - STALE_AFTER_MILLIS),
        lastUpdatedEpochMillis = updatedAtEpochMillis,
        location = if (latitude == null || longitude == null || capturedAtEpochMillis == null) null else LiveLocation(latitude, longitude, capturedAtEpochMillis),
    )

    private companion object {
        const val STALE_AFTER_MILLIS = 60_000L
    }

    private fun demoTripId(routeId: String) = "demo-trip-$routeId"
}
