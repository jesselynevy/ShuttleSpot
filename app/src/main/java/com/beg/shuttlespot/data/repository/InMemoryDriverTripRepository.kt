package com.beg.shuttlespot.data.repository

import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.model.StopPassengerDemand
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InMemoryDriverTripRepository @Inject constructor() : DriverTripRepository {
    private var trip: DriverTripSnapshot? = DriverTripSnapshot(
        tripId = "trip-bsd-1",
        routeId = "bsd_umn",
        vehicleLabel = "D 8801 VBN",
        status = TripLifecycle.NOT_STARTED,
        currentStopName = null,
        nextStopName = DEMO_STOPS.first(),
        currentStopSequence = 0,
        totalStops = DEMO_STOPS.size,
        waitingPassengerCount = 2,
    )

    override suspend fun getAssignedTrip(): DriverTripSnapshot? = trip

    override suspend fun getStopDemand(tripId: String): List<StopPassengerDemand> {
        val current = trip?.takeIf { it.tripId == tripId } ?: return emptyList()
        return DEMO_STOPS.mapIndexed { index, name ->
            val sequence = index + 1
            StopPassengerDemand(
                stopId = "bsd_umn_$sequence",
                stopSequence = sequence,
                stopName = name,
                confirmedPassengerCount = if (sequence == current.currentStopSequence + 1) {
                    current.waitingPassengerCount
                } else {
                    0
                },
            )
        }
    }

    override suspend fun startTrip(tripId: String): DriverTripSnapshot = update {
        it.copy(
            status = TripLifecycle.ACTIVE,
            currentStopName = DEMO_STOPS.first(),
            nextStopName = DEMO_STOPS.getOrNull(1),
            currentStopSequence = 1,
            totalStops = DEMO_STOPS.size,
        )
    }

    override suspend fun advanceStop(tripId: String): DriverTripSnapshot = update { current ->
        val nextSequence = (current.currentStopSequence + 1)
            .coerceAtMost(current.totalStops)
        current.copy(
            currentStopSequence = nextSequence,
            currentStopName = DEMO_STOPS.getOrNull(nextSequence - 1) ?: current.currentStopName,
            nextStopName = DEMO_STOPS.getOrNull(nextSequence),
        )
    }

    override suspend fun finishTrip(tripId: String): DriverTripSnapshot = update {
        it.copy(status = TripLifecycle.COMPLETED, nextStopName = null)
    }

    private fun update(
        block: (DriverTripSnapshot) -> DriverTripSnapshot,
    ): DriverTripSnapshot {
        val updated = block(requireNotNull(trip))
        trip = updated
        return updated
    }

    override suspend fun publishLocation(
        tripId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtEpochMillis: Long,
    ) {
        android.util.Log.d("DriverTrip", "publishLocation(demo) trip=$tripId lat=$latitude lng=$longitude")
    }

    private companion object {
        val DEMO_STOPS = listOf(
            "Halte Pasar Modern BSD",
            "Halte Seberang Telkom",
            "Halte depan Mall WTC Villa Melati Mas",
            "Halte Assobirin",
            "Halte Bundaran Alam Sutera",
            "Gerbang Gading Serpong",
            "Paramount",
            "Dormitory",
            "UMN",
        )
    }
}
