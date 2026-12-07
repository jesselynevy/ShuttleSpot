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
import com.beg.shuttlespot.core.model.RouteDetails
import com.beg.shuttlespot.core.model.RouteSelection
import com.beg.shuttlespot.core.model.TripStatus
import com.beg.shuttlespot.data.local.CachedBoardingIntentEntity
import com.beg.shuttlespot.data.local.OutboxEntity
import com.beg.shuttlespot.data.local.OutboxOperation
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.local.TripSnapshotEntity
import com.beg.shuttlespot.data.location.DemoLocationUpdate
import com.beg.shuttlespot.data.location.DriverLocationStore
import com.beg.shuttlespot.data.sync.OutboxSyncTrigger
import com.beg.shuttlespot.data.remote.PassengerMutationRemote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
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
    private val routeRepository: RouteRepository? = null,
    private val driverLocationStore: DriverLocationStore? = null,
    private val passengerMutationRemote: PassengerMutationRemote,
) : PassengerTripRepository {
    private val demoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val demoDeriver = PassengerStatusDeriver()

    init {
        val routes = routeRepository
        val locations = driverLocationStore
        if (BuildConfig.USE_DEMO_DATA && routes != null && locations != null) {
            demoScope.launch {
                routes.observePrimarySelection()
                    .flatMapLatest { selection ->
                        if (selection == null) {
                            demoDeriver.reset()
                            flowOf(null)
                        } else {
                            combine(
                                routes.observeRouteDetails(selection.routeId),
                                locations.demoUpdate,
                            ) { details, update ->
                                if (details != null && update?.routeId == selection.routeId) {
                                    DemoPassengerLocationContext(selection, details, update)
                                } else {
                                    null
                                }
                            }
                        }
                    }
                    .collectLatest { context ->
                        if (context == null) {
                            demoDeriver.reset()
                        } else {
                            writeDemoLocationSnapshot(context)
                        }
                    }
            }
        }
    }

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

    override suspend fun confirmPassengerBoarded(tripId: String, stopId: String) {
        val profileId = requireNotNull(sessions.observeSession().first()?.profileId) {
            "Sesi diperlukan untuk mengonfirmasi sudah naik."
        }
        val existing = requireNotNull(dao.getBoardingIntent(profileId, tripId, stopId)) {
            "Konfirmasi minat naik belum tersimpan."
        }
        if (existing.status == BoardingIntentStatus.BOARDED.name) return
        require(existing.status == BoardingIntentStatus.CONFIRMED.name) {
            "Tunggu sampai konfirmasi minat naik tersinkron."
        }

        if (!BuildConfig.USE_DEMO_DATA) {
            passengerMutationRemote.confirmPassengerBoarded(tripId, stopId)
        }
        dao.upsertBoardingIntent(
            existing.copy(
                status = BoardingIntentStatus.BOARDED.name,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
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

    private suspend fun writeDemoLocationSnapshot(context: DemoPassengerLocationContext) {
        val selection = context.selection
        val routeId = selection.routeId
        val orderedStops = context.details.stops.sortedBy { it.sequence }
        val routePath = context.details.path.takeIf { it.size >= 2 }
            ?: orderedStops.mapNotNull { stop ->
                val latitude = stop.latitude ?: return@mapNotNull null
                val longitude = stop.longitude ?: return@mapNotNull null
                GeoPoint(latitude, longitude)
            }
        if (routePath.size < 2) return

        val cumulativeMeters = RoutePaths.cumulativeMeters(routePath)
        val resolvedStops = orderedStops.mapNotNull { stop ->
            val latitude = stop.latitude ?: return@mapNotNull null
            val longitude = stop.longitude ?: return@mapNotNull null
            val point = GeoPoint(latitude, longitude)
            PassengerStatusDeriver.ResolvedStop(
                id = stop.id,
                name = stop.name,
                point = point,
                routeProgress = RoutePaths.progressNear(routePath, cumulativeMeters, point),
            )
        }.sortedBy { it.routeProgress }
        if (resolvedStops.size < 2) return

        val tripId =
            if (BuildConfig.USE_DEMO_GPS) context.update.tripId
            else demoTripId(routeId)

        val profileId = sessions.observeSession().first()?.profileId ?: return
        val boardingIntent = dao.getBoardingIntent(profileId, tripId, selection.pickupStopId)
        val confirmed = boardingIntent?.status in setOf(
            BoardingIntentStatus.CONFIRMED.name,
            BoardingIntentStatus.PENDING_SYNC.name,
            BoardingIntentStatus.BOARDED.name,
        )
        val location = context.update.location
        val derived = demoDeriver.deriveFromPoint(
            busPoint = GeoPoint(location.latitude, location.longitude),
            routePath = routePath,
            cumulativeMeters = cumulativeMeters,
            stops = resolvedStops,
            pickupStopId = selection.pickupStopId,
            confirmed = confirmed,
        )
        val now = location.capturedAtEpochMillis
        val snapshot = dao.getTripSnapshot(routeId) ?: TripSnapshotEntity(
            tripId = tripId,
            routeId = routeId,
            vehicleLabel = "D 8801 VBN",
            status = derived.status.name,
            progress = derived.progress,
            previousStopName = derived.previousStopName,
            nextStopName = derived.nextStopName,
            etaMinutes = derived.etaMinutes,
            latitude = location.latitude,
            longitude = location.longitude,
            capturedAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        dao.upsertTripSnapshot(
            snapshot.copy(
                tripId = tripId,
                vehicleLabel = "D 8801 VBN",
                status = derived.status.name,
                progress = derived.progress,
                previousStopName = derived.previousStopName,
                nextStopName = derived.nextStopName,
                etaMinutes = derived.etaMinutes,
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

    private data class DemoPassengerLocationContext(
        val selection: RouteSelection,
        val details: RouteDetails,
        val update: DemoLocationUpdate,
    )
}
