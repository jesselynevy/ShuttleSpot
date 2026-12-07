package com.beg.shuttlespot.data.repository

// Overview: Defines in memory passenger trip repository for the data repository area of ShuttleSpot.

// Dependencies used by this file.
import com.beg.shuttlespot.core.model.ActiveTripSnapshot
import com.beg.shuttlespot.core.model.BoardingIntent
import com.beg.shuttlespot.core.model.BoardingIntentStatus
import com.beg.shuttlespot.core.model.EtaEstimate
import com.beg.shuttlespot.core.model.GeoPoint
import com.beg.shuttlespot.core.model.LiveLocation
import com.beg.shuttlespot.core.model.RouteSelection
import com.beg.shuttlespot.data.repository.PassengerStatusDeriver.ResolvedStop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

private data class DemoRouteContext(
    val routeId: String,
    val routePath: List<GeoPoint>,
    val cumulativeMeters: DoubleArray,
    val stops: List<ResolvedStop>,
    val selection: RouteSelection,
)

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
// Defines the in memory passenger trip repository type.
class InMemoryPassengerTripRepository @Inject constructor(
    private val routeRepository: RouteRepository,
) : PassengerTripRepository {
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Logika derivasi status + progress + sticky dipisah ke kelas murni yang dibagi dengan
    // streamer realtime (PassengerLocationStreamer). Instansi sendiri -> sticky demo terpisah.
    private val deriver = PassengerStatusDeriver()
    // for trip ids of selected route
    private fun demoTripId(routeId: String) = "demo-trip-$routeId"
    // function untuk menyimpulkan routeId, titik2 routepath, jarak kumulatif, stops, dan pilihan pilihan rute
    private val routeContextFlow: Flow<DemoRouteContext?> =
        routeRepository.observePrimarySelection().flatMapLatest { selection ->
            if (selection == null) {
                flowOf(null)
            } else {
                routeRepository.observeRouteDetails(selection.routeId).map { details ->
                    details ?: return@map null

                    val orderedStops = details.stops.sortedBy { it.sequence }
                    val routePath = details.path
                        .takeIf { it.size >= 2 }
                        ?: orderedStops.mapNotNull { stop ->
                            val lat = stop.latitude ?: return@mapNotNull null
                            val lng = stop.longitude ?: return@mapNotNull null
                            GeoPoint(lat, lng)
                        }

                    val cumulativeMeters = RoutePaths.cumulativeMeters(routePath)
                    val resolvedStops = orderedStops.mapNotNull { stop ->
                        val lat = stop.latitude ?: return@mapNotNull null
                        val lng = stop.longitude ?: return@mapNotNull null
                        val point = GeoPoint(lat, lng)

                        ResolvedStop(
                            id = stop.id,
                            name = stop.name,
                            point = point,
                            routeProgress = RoutePaths.progressNear(
                                points = routePath,
                                cumulativeMeters = cumulativeMeters,
                                target = point,
                            ),
                        )
                    }.sortedBy { it.routeProgress }

                    DemoRouteContext(
                        routeId = selection.routeId,
                        routePath = routePath,
                        cumulativeMeters = cumulativeMeters,
                        stops = resolvedStops,
                        selection = selection,
                    )
                }
            }
        }
    // Defines the bus tick type.
    private data class BusTick(val routeProgress: Float, val isAtStop: Boolean, val arrivedStopIndex: Int?)



    private val primarySelectionFlow: Flow<RouteSelection?> =
        routeRepository.observePrimarySelection()

    private val intent = MutableStateFlow<BoardingIntent?>(null)

    // creates static demo trip snapshot of selected route
    private val activeTrip: StateFlow<ActiveTripSnapshot?> =
        combine(routeContextFlow, intent) { context, boardingIntent ->
            if (context == null || context.stops.size < 2) {
                null
            } else {
                snapshotFor(
                    tick = BusTick(
                        routeProgress = 0f,
                        isAtStop = true,
                        arrivedStopIndex = 0,
                    ),
                    context = context,
                    boardingIntent = boardingIntent,
                )
            }
        }.stateIn(
            repositoryScope,
            SharingStarted.Eagerly,
            null,
        )
    /**
     * Menyusun [ActiveTripSnapshot] untuk user demo: hitung apakah user sudah konfirmasi naik,
     * lalu delegasikan derivasi status/progress/ETA ke [PassengerStatusDeriver] (dibagi dengan
     * streamer realtime), dan bungkus hasilnya dengan identitas bus demo (tripId/vehicleLabel).
     */
    // Handles the snapshot for responsibility.
    private fun snapshotFor(
        tick: BusTick,
        context: DemoRouteContext,
        boardingIntent: BoardingIntent?,
    ): ActiveTripSnapshot {
        val selection = context.selection

        val confirmed = boardingIntent?.let { intent ->
            intent.tripId == demoTripId(context.routeId) &&
                    intent.stopId == selection.pickupStopId &&
                    intent.status == BoardingIntentStatus.CONFIRMED
        } == true

        val derived = deriver.derive(
            routePath = context.routePath,
            cumulativeMeters = context.cumulativeMeters,
            routeProgress = tick.routeProgress,
            isAtStop = tick.isAtStop,
            arrivedStopIndex = tick.arrivedStopIndex,
            stops = context.stops,
            pickupStopId = context.selection.pickupStopId,
            confirmed = confirmed,
        )

        val now = System.currentTimeMillis()
        return ActiveTripSnapshot(
            tripId = demoTripId(context.routeId), routeId = context.routeId, vehicleLabel = "D 8801 VBN",
            status = derived.status,
            progress = derived.progress,
            previousStopName = derived.previousStopName,
            nextStopName = derived.nextStopName,
            eta = EtaEstimate(minutes = derived.etaMinutes),
            lastUpdatedEpochMillis = now,
            location = LiveLocation(derived.point.latitude, derived.point.longitude, now),
        )
    }

    // Implements framework behavior for observe active trip.
    override fun observeActiveTrip(routeId: String): Flow<ActiveTripSnapshot?> =
        activeTrip.map { trip -> trip?.takeIf { it.routeId == routeId } }
    // Implements framework behavior for observe boarding intent.
    override fun observeBoardingIntent(tripId: String, stopId: String): Flow<BoardingIntent?> =
        intent.map { current -> current?.takeIf { it.tripId == tripId && it.stopId == stopId } }

    // Implements framework behavior for submit boarding intent.
    override suspend fun submitBoardingIntent(tripId: String, stopId: String, idempotencyKey: String): BoardingIntent {
        val existing = intent.value
        // One passenger can have only one intent for a trip and pickup stop. This makes
        // retries safe even if a caller creates a new idempotency key.
        if (existing?.tripId == tripId && existing.stopId == stopId) return existing
        return BoardingIntent(tripId, stopId, BoardingIntentStatus.CONFIRMED, idempotencyKey)
            .also { intent.value = it }
    }

    // Implements framework behavior for cancel boarding intent.
    override suspend fun cancelBoardingIntent(tripId: String, stopId: String) {
        if (intent.value?.tripId == tripId && intent.value?.stopId == stopId) {
            intent.value = intent.value?.copy(status = BoardingIntentStatus.CANCELLED)
        }
    }

    override suspend fun confirmPassengerBoarded(tripId: String, stopId: String) {
        if (intent.value?.tripId == tripId && intent.value?.stopId == stopId) {
            intent.value = intent.value?.copy(status = BoardingIntentStatus.BOARDED)
        }
    }

}
