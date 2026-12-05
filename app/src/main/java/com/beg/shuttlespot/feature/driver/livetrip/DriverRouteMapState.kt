package com.beg.shuttlespot.feature.driver.livetrip

import com.beg.shuttlespot.core.model.GeoPoint
import com.beg.shuttlespot.core.model.LiveLocation
import com.beg.shuttlespot.core.model.Stop
import com.beg.shuttlespot.core.ui.components.MapMarker
import com.beg.shuttlespot.core.ui.components.MarkerKind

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
                MapMarker("driver-bus", location.latitude, location.longitude, MarkerKind.Bus, title = "Posisi bus")
            }
            return stopMarkers + listOfNotNull(busMarker)
        }
}
