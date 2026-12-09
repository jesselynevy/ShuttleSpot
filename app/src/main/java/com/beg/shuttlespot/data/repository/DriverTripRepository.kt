package com.beg.shuttlespot.data.repository

import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.StopPassengerDemand
import com.beg.shuttlespot.core.model.Vehicle

interface DriverTripRepository {
    suspend fun getAssignedTrip(): DriverTripSnapshot?
    suspend fun createTrip(routeId: String, vehicleId: String): DriverTripSnapshot
    suspend fun getActiveVehicles(): List<Vehicle>
    suspend fun getStopDemand(tripId: String): List<StopPassengerDemand>
    suspend fun startTrip(tripId: String): DriverTripSnapshot
    suspend fun advanceStop(tripId: String): DriverTripSnapshot
    suspend fun finishTrip(tripId: String): DriverTripSnapshot
    suspend fun publishLocation(
        tripId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtEpochMillis: Long,
    )
}

class DriverTripException(message: String) : Exception(message)
