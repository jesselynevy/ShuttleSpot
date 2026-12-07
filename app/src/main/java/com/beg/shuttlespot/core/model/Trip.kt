package com.beg.shuttlespot.core.model
import com.beg.shuttlespot.core.ui.components.MapMarker
import com.beg.shuttlespot.core.ui.components.MarkerKind

// Overview: Defines trip for the core model area of ShuttleSpot.

enum class TripStatus { NO_ACTIVE_BUS, EN_ROUTE, AT_PICKUP, WAITING_AT_OTHERSTOP, MISSED, RIDING, COMPLETED, NOT_STARTED }

// Defines the live location type.
data class LiveLocation(
    val latitude: Double,
    val longitude: Double,
    val capturedAtEpochMillis: Long
)

// Defines the eta estimate type.
data class EtaEstimate(
    val minutes: Int?,
    val isStale: Boolean = false
)

// Defines the active trip snapshot type.
data class ActiveTripSnapshot(
    val tripId: String,
    val routeId: String,
    val vehicleLabel: String,
    val status: TripStatus,
    val progress: Float,
    /** Halte yang baru dilewati/ditinggalkan bus pada ruas yang sedang berjalan sekarang. */
    val previousStopName: String? = null,
    val nextStopName: String?,
    val eta: EtaEstimate,
    val lastUpdatedEpochMillis: Long?,
    val location: LiveLocation?
)

// Defines the boarding intent status type.
enum class BoardingIntentStatus { NONE, PENDING_SYNC, CONFIRMED, BOARDED, CANCELLED, UNAVAILABLE }

// Defines the boarding intent type.
data class BoardingIntent(
    val tripId: String,
    val stopId: String,
    val status: BoardingIntentStatus,
    val idempotencyKey: String
)

enum class TripLifecycle { NOT_STARTED, ACTIVE, COMPLETED }

data class DriverTripSnapshot(
    val tripId: String,
    val routeId: String,
    val vehicleLabel: String,
    val status: TripLifecycle,
    val currentStopName: String?,
    val nextStopName: String?,
    val currentStopSequence: Int,
    val totalStops: Int,
    val waitingPassengerCount: Int
)

/** Number of passengers who explicitly confirmed boarding intent or boarded at one stop on one trip. */
data class StopPassengerDemand(
    val stopId: String,
    val stopSequence: Int,
    val stopName: String,
    val waitingPassengerCount: Int = 0,
    val boardedPassengerCount: Int = 0,
)

// defines the state of the current driver's live trip
data class DriverRouteMapState(
    val routeName: String = "",
    val stops: List<Stop> = emptyList(),
    val path: List<GeoPoint> = emptyList(),
    val busLocation: LiveLocation? = null,
    val isAtNextStop: Boolean = false,
) {
    val markers: List<MapMarker>
        get() {
            val stopMarkers = stops.mapNotNull { stop ->
                val latitude = stop.latitude ?: return@mapNotNull null
                val longitude = stop.longitude ?: return@mapNotNull null
                MapMarker(
                    id = stop.id,
                    latitude = latitude,
                    longitude = longitude,
                    kind = MarkerKind.Stop,
                    title = stop.name,
                    schedule = stop.scheduledTime,
                )
            }
            val busMarker = busLocation?.let { location ->
                MapMarker(
                    "driver-bus",
                    location.latitude,
                    location.longitude,
                    MarkerKind.Bus,
                    title = "Posisi bus"
                )
            }
            return stopMarkers + listOfNotNull(busMarker)
        }
}

