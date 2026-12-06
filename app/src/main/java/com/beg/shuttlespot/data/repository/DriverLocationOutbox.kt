package com.beg.shuttlespot.data.repository

import com.beg.shuttlespot.data.local.OutboxEntity
import com.beg.shuttlespot.data.local.OutboxOperation
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.sync.OutboxSyncTrigger
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import com.beg.shuttlespot.core.model.LiveLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persists each GPS sample before asking WorkManager to deliver it. */
@Singleton
class DriverLocationOutbox @Inject constructor(
    private val dao: ShuttleSpotDao,
    private val syncTrigger: OutboxSyncTrigger,
) {
    private val _latestLocation = MutableStateFlow<LiveLocation?>(null)
    val latestLocation = _latestLocation.asStateFlow()
    suspend fun enqueue(
        tripId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtEpochMillis: Long,
    ) {
        _latestLocation.value = LiveLocation(
            latitude = latitude,
            longitude = longitude,
            capturedAtEpochMillis = capturedAtEpochMillis,
        )

        val key = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val payload = JSONObject()
            .put("tripId", tripId)
            .put("latitude", latitude)
            .put("longitude", longitude)
            .put("accuracyMeters", accuracyMeters)
            .put("capturedAtEpochMillis", capturedAtEpochMillis)
            .toString()

        dao.enqueue(
            OutboxEntity(
                idempotencyKey = key,
                operationType = OutboxOperation.PUBLISH_VEHICLE_LOCATION.name,
                aggregateKey = tripId,
                payload = payload,
                createdAtEpochMillis = now,
            ),
        )
        dao.trimLocationOutbox(tripId, MAX_PENDING_PER_TRIP)
        dao.deleteExpiredLocationOutbox(now - MAX_LOCATION_AGE_MILLIS)
        syncTrigger.enqueue()
    }

    suspend fun clearTrip(tripId: String) {
        dao.deleteTripLocationOutbox(tripId)
    }

    private companion object {
        const val MAX_PENDING_PER_TRIP = 20
        const val MAX_LOCATION_AGE_MILLIS = 10 * 60 * 1000L
    }
}
