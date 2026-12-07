package com.beg.shuttlespot.data.location

import com.beg.shuttlespot.core.model.LiveLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** In-process read model for the latest GPS fix collected by the driver service. */
@Singleton
class DriverLocationStore @Inject constructor() {
    private val _latest = MutableStateFlow<LiveLocation?>(null)
    val latest = _latest.asStateFlow()

    private val _demoUpdate = MutableStateFlow<DemoLocationUpdate?>(null)
    val demoUpdate = _demoUpdate.asStateFlow()

    fun update(location: LiveLocation) {
        _latest.value = location
    }

    fun updateDemo(tripId: String, routeId: String, location: LiveLocation) {
        _latest.value = location
        _demoUpdate.value = DemoLocationUpdate(tripId, routeId, location)
    }

    fun clearDemo() {
        _latest.value = null
        _demoUpdate.value = null
    }
}

data class DemoLocationUpdate(
    val tripId: String,
    val routeId: String,
    val location: LiveLocation,
)
