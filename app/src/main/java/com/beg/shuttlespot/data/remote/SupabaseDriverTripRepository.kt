package com.beg.shuttlespot.data.remote

import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.model.StopPassengerDemand
import com.beg.shuttlespot.core.model.Vehicle
import com.beg.shuttlespot.data.repository.DriverTripException
import com.beg.shuttlespot.data.repository.DriverTripRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import java.time.Instant

@Serializable
internal data class RemoteDriverTripDto(
    @SerialName("trip_id") val tripId: String,
    @SerialName("route_id") val routeId: String,
    @SerialName("vehicle_label") val vehicleLabel: String,
    val status: String,
    @SerialName("current_stop_name") val currentStopName: String? = null,
    @SerialName("next_stop_name") val nextStopName: String? = null,
    @SerialName("current_stop_sequence") val currentStopSequence: Int,
    @SerialName("total_stops") val totalStops: Int,
    @SerialName("waiting_passenger_count") val waitingPassengerCount: Int,
)

internal fun RemoteDriverTripDto.toDomain() = DriverTripSnapshot(
    tripId = tripId,
    routeId = routeId,
    vehicleLabel = vehicleLabel,
    status = when (status) {
        "not_started" -> TripLifecycle.NOT_STARTED
        "active" -> TripLifecycle.ACTIVE
        "completed" -> TripLifecycle.COMPLETED
        else -> error("Unsupported driver trip status: $status")
    },
    currentStopName = currentStopName,
    nextStopName = nextStopName,
    currentStopSequence = currentStopSequence,
    totalStops = totalStops,
    waitingPassengerCount = waitingPassengerCount,
)

@Serializable
internal data class RemoteStopDemandDto(
    @SerialName("stop_id") val stopId: String,
    @SerialName("stop_sequence") val stopSequence: Int,
    @SerialName("stop_name") val stopName: String,
    @SerialName("waiting_passenger_count") val waitingPassengerCount: Long = 0,
    @SerialName("boarded_passenger_count") val boardedPassengerCount: Long = 0,
)

internal fun RemoteStopDemandDto.toDomain() = StopPassengerDemand(
    stopId = stopId,
    stopSequence = stopSequence,
    stopName = stopName,
    waitingPassengerCount = waitingPassengerCount.toInt(),
    boardedPassengerCount = boardedPassengerCount.toInt(),
)

@Serializable
internal data class RemoteVehicleDto(
    val id: String,
    val label: String,
)

@Singleton
class SupabaseDriverTripRepository @Inject constructor(
    private val clientProvider: Provider<SupabaseClient>,
) : DriverTripRepository {
    override suspend fun getAssignedTrip(): DriverTripSnapshot? = runRemote {
        clientProvider.get().postgrest
            .rpc("get_assigned_trip")
            .decodeAsOrNull<RemoteDriverTripDto>()
            ?.toDomain()
    }

    override suspend fun createTrip(routeId: String, vehicleId: String): DriverTripSnapshot = runRemote {
        clientProvider.get().postgrest.rpc(
            function = "create_driver_trip",
            parameters = buildJsonObject {
                put("p_route_id", routeId)
                put("p_vehicle_id", vehicleId)
            },
        ).decodeAs<RemoteDriverTripDto>().toDomain()
    }

    override suspend fun getActiveVehicles(): List<Vehicle> = runRemote {
        clientProvider.get().postgrest.from("vehicles")
            .select { filter { eq("active", true) } }
            .decodeList<RemoteVehicleDto>()
            .map { Vehicle(it.id, it.label) }
    }

    override suspend fun getStopDemand(tripId: String): List<StopPassengerDemand> = runRemote {
        clientProvider.get().postgrest.rpc(
            function = "get_stop_demand",
            parameters = buildJsonObject { put("p_trip_id", tripId) },
        ).decodeList<RemoteStopDemandDto>().map(RemoteStopDemandDto::toDomain)
    }

    override suspend fun startTrip(tripId: String): DriverTripSnapshot =
        mutate("start_assigned_trip", tripId)

    override suspend fun advanceStop(tripId: String): DriverTripSnapshot =
        mutate("advance_trip_stop", tripId)

    override suspend fun finishTrip(tripId: String): DriverTripSnapshot =
        mutate("finish_assigned_trip", tripId)

    private suspend fun mutate(
        function: String,
        tripId: String,
    ): DriverTripSnapshot = runRemote {
        clientProvider.get().postgrest.rpc(
            function = function,
            parameters = buildJsonObject { put("p_trip_id", tripId) },
        ).decodeAs<RemoteDriverTripDto>().toDomain()
    }

    private suspend fun <T> runRemote(block: suspend () -> T): T = try {
        block()
    } catch (error: Exception) {
        throw DriverTripException(error.toDriverTripMessage())
    }

    override suspend fun publishLocation(
        tripId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtEpochMillis: Long,
    ) {
        try {
            clientProvider.get().postgrest.rpc(
                function = "publish_vehicle_location",
                parameters = buildJsonObject {
                    put("p_trip_id", tripId)
                    put("p_latitude", latitude)
                    put("p_longitude", longitude)
                    put("p_accuracy_meters", accuracyMeters)
                    put("p_captured_at", Instant.ofEpochMilli(capturedAtEpochMillis).toString())
                },
            )
        } catch (error: Exception) {
            android.util.Log.w("DriverTrip", "publishLocation failed: ${error.message}")
        }
    }
}

internal fun Throwable.toDriverTripMessage(): String {
    val raw = message.orEmpty().lowercase()
    return when {
        "final stop" in raw -> "Capai halte terakhir sebelum menyelesaikan perjalanan."
        "only an active trip" in raw -> "Perjalanan belum aktif atau sudah selesai."
        "start once" in raw -> "Perjalanan ini sudah pernah dimulai."
        "assigned trip not found" in raw -> "Trip ini tidak ditugaskan kepada Anda."
        "active driver" in raw -> "Akun driver belum siap menjalankan trip."
        else -> "Data perjalanan belum dapat diperbarui. Silakan coba lagi."
    }
}
