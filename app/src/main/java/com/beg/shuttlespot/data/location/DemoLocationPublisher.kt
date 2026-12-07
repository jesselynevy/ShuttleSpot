package com.beg.shuttlespot.data.location

import com.beg.shuttlespot.BuildConfig
import com.beg.shuttlespot.core.model.GeoPoint
import com.beg.shuttlespot.core.model.LiveLocation
import com.beg.shuttlespot.data.repository.DriverLocationOutbox
import com.beg.shuttlespot.data.repository.DriverTripRepository
import com.beg.shuttlespot.data.repository.RoutePaths
import com.beg.shuttlespot.data.repository.RouteRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Replays route GPS locally; connected demo-GPS builds also queue samples for Supabase sync. */
@Singleton
class DemoLocationPublisher @Inject constructor(
    private val trips: DriverTripRepository,
    private val routes: RouteRepository,
    private val locations: DriverLocationStore,
    private val locationOutbox: DriverLocationOutbox,
) : LocationPublisher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var simulationJob: Job? = null

    override suspend fun start(tripId: String) {
        stop()
        if (!BuildConfig.USE_DEMO_DATA && !BuildConfig.USE_DEMO_GPS) return

        // Driver Home can be opened before Passenger Route Selection has populated the Room demo cache.
        routes.refreshRoutes()
        val trip = trips.getAssignedTrip()?.takeIf { it.tripId == tripId } ?: return
        val details = routes.observeRouteDetails(trip.routeId).first() ?: return
        val orderedStops = details.stops.sortedBy { it.sequence }
        val routePath = details.path.takeIf { it.size >= 2 }
            ?: orderedStops.mapNotNull { stop ->
                val latitude = stop.latitude ?: return@mapNotNull null
                val longitude = stop.longitude ?: return@mapNotNull null
                GeoPoint(latitude, longitude)
            }
        if (routePath.size < 2) return

        val cumulativeMeters = RoutePaths.cumulativeMeters(routePath)
        val stopTargets = orderedStops.mapNotNull { stop ->
            val latitude = stop.latitude ?: return@mapNotNull null
            val longitude = stop.longitude ?: return@mapNotNull null
            val point = GeoPoint(latitude, longitude)
            StopTarget(
                sequence = stop.sequence,
                point = point,
                progress = RoutePaths.progressNear(routePath, cumulativeMeters, point),
            )
        }.sortedBy { it.progress }

        simulationJob = scope.launch {
            // Resume at the next stop for this trip. Starting at stop 1 while the
            // trip snapshot already points to stop N means the driver card waits
            // for a different coordinate than the simulator is publishing.
            var nextStopIndex = stopTargets.indexOfFirst {
                it.sequence > trip.currentStopSequence
            }.let { if (it < 0) stopTargets.size else it }
            var elapsedMillis = stopTargets.firstOrNull {
                it.sequence == trip.currentStopSequence
            }?.progress
                ?.let { (it * ROUTE_DURATION_MILLIS).toLong() }
                ?: 0L
            var lastOutboxEnqueueAtMillis = 0L

            while (isActive && elapsedMillis <= ROUTE_DURATION_MILLIS) {
                val progress = (elapsedMillis.toFloat() / ROUTE_DURATION_MILLIS).coerceIn(0f, 1f)
                val nextStop = stopTargets.getOrNull(nextStopIndex)

                if (nextStop != null && progress >= nextStop.progress) {
                    // Stay at this stop until the driver advances the trip sequence.
                    while (isActive) {
                        lastOutboxEnqueueAtMillis = publish(
                            trip.tripId,
                            trip.routeId,
                            nextStop.point,
                            lastOutboxEnqueueAtMillis,
                        )
                        delay(STOP_PROGRESS_POLL_MILLIS)

                        val refreshedTripResult = runCatching { trips.getAssignedTrip() }
                        if (refreshedTripResult.isFailure) continue
                        val refreshedTrip = refreshedTripResult.getOrNull()
                            ?.takeIf { it.tripId == trip.tripId }
                            ?: return@launch
                        if (refreshedTrip.status != com.beg.shuttlespot.core.model.TripLifecycle.ACTIVE) {
                            return@launch
                        }
                        if (refreshedTrip.currentStopSequence >= nextStop.sequence) break
                    }
                    if (!isActive) break
                    nextStopIndex++
                    continue
                }

                lastOutboxEnqueueAtMillis = publish(
                    tripId = trip.tripId,
                    routeId = trip.routeId,
                    point = RoutePaths.pointAt(routePath, cumulativeMeters, progress),
                    lastOutboxEnqueueAtMillis = lastOutboxEnqueueAtMillis,
                )

                if (elapsedMillis >= ROUTE_DURATION_MILLIS) break
                delay(TICK_MILLIS)
                elapsedMillis += TICK_MILLIS
            }
        }
    }

    override suspend fun stop() {
        simulationJob?.cancelAndJoin()
        simulationJob = null
        locations.clearDemo()
    }

    private suspend fun publish(
        tripId: String,
        routeId: String,
        point: GeoPoint,
        lastOutboxEnqueueAtMillis: Long,
    ): Long {
        val now = System.currentTimeMillis()
        locations.updateDemo(
            tripId = tripId,
            routeId = routeId,
            location = LiveLocation(point.latitude, point.longitude, now),
        )
        if (shouldSyncDemoGps() && now - lastOutboxEnqueueAtMillis >= SUPABASE_SYNC_INTERVAL_MILLIS) {
            locationOutbox.enqueue(
                tripId = tripId,
                latitude = point.latitude,
                longitude = point.longitude,
                accuracyMeters = null,
                capturedAtEpochMillis = now,
            )
            return now
        }
        return lastOutboxEnqueueAtMillis
    }

    private fun shouldSyncDemoGps(): Boolean =
        BuildConfig.USE_DEMO_GPS && !BuildConfig.USE_DEMO_DATA

    private data class StopTarget(
        val sequence: Int,
        val point: GeoPoint,
        val progress: Float,
    )

    private companion object {
        const val ROUTE_DURATION_MILLIS = 60_000L
        const val TICK_MILLIS = 80L
        const val STOP_PROGRESS_POLL_MILLIS = 1_000L
        const val SUPABASE_SYNC_INTERVAL_MILLIS = 1_000L
    }
}
