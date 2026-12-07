package com.beg.shuttlespot.feature.driver.livetrip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beg.shuttlespot.core.model.DriverRouteMapState
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.GeoPoint
import com.beg.shuttlespot.core.model.StopPassengerDemand
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.data.location.DriverLocationStore
import com.beg.shuttlespot.data.location.LocationPublisher
import com.beg.shuttlespot.data.repository.DriverLocationOutbox
import com.beg.shuttlespot.data.repository.DriverTripRepository
import com.beg.shuttlespot.data.repository.RoutePaths
import com.beg.shuttlespot.data.repository.RouteRepository
import com.beg.shuttlespot.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DriverLiveTripUiState {
    data object Loading : DriverLiveTripUiState
    data object NoAssignment : DriverLiveTripUiState
    data class Ready(val trip: DriverTripSnapshot, val actionInProgress: Boolean = false) : DriverLiveTripUiState
    data class Error(val message: String) : DriverLiveTripUiState
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class DriverLiveTripViewModel @Inject constructor(
    private val trips: DriverTripRepository,
    private val locationPublisher: LocationPublisher,
    private val locationOutbox: DriverLocationOutbox,
    private val locations: DriverLocationStore,
    private val routes: RouteRepository,
    sessions: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<DriverLiveTripUiState>(DriverLiveTripUiState.Loading)
    val state: StateFlow<DriverLiveTripUiState> = _state.asStateFlow()

    val routeDetails = state
        .map { (it as? DriverLiveTripUiState.Ready)?.trip?.routeId }
        .distinctUntilChanged()
        .flatMapLatest { routeId -> routeId?.let(routes::observeRouteDetails) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val stopDemands: StateFlow<List<StopPassengerDemand>> = state
        .map {
            (it as? DriverLiveTripUiState.Ready)?.trip
                ?.takeIf { trip -> trip.status == TripLifecycle.ACTIVE }
                ?.tripId
        }
        .distinctUntilChanged()
        .flatMapLatest { tripId ->
            if (tripId == null) flowOf(emptyList())
            else flow {
                while (true) {
                    emit(runCatching { trips.getStopDemand(tripId) }.getOrDefault(emptyList()))
                    delay(STOP_DEMAND_REFRESH_MILLIS)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val mapState: StateFlow<DriverRouteMapState> = combine(routeDetails, state, locations.latest) { details, tripState, location ->
        val trip = (tripState as? DriverLiveTripUiState.Ready)?.trip
        val finalStopReached = trip != null && trip.currentStopSequence >= trip.totalStops

        val targetStopSequence = trip?.let {
            if (finalStopReached) it.currentStopSequence else it.currentStopSequence + 1
        }
        val targetStop = details?.stops?.firstOrNull { it.sequence == targetStopSequence }
        val atTargetStop =
            location != null &&
                    targetStop?.latitude != null &&
                    targetStop.longitude != null &&
                    RoutePaths.haversineMeters(
                        GeoPoint(location.latitude, location.longitude),
                        GeoPoint(targetStop.latitude, targetStop.longitude),
                    ) <= ARRIVAL_RADIUS_METERS
        DriverRouteMapState(
            routeName = details?.route?.name.orEmpty(),
            stops = details?.stops.orEmpty().sortedBy { it.sequence },
            path = details?.path.orEmpty(),
            busLocation = location,
            isAtNextStop = atTargetStop,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DriverRouteMapState())

    init {
        viewModelScope.launch {
            sessions.observeSession().collectLatest { session ->
                if (session?.role == UserRole.DRIVER && !session.mustChangePassword) loadTrip()
                else _state.value = DriverLiveTripUiState.NoAssignment
            }
        }
    }

    fun retry() = viewModelScope.launch { loadTrip() }
    fun advanceStop() = mutate { trip -> trips.advanceStop(trip.tripId) }
    fun finishTrip() = mutate { trip ->
        if (trip.currentStopSequence < trip.totalStops) {
            trips.advanceStop(trip.tripId)
        }
        trips.finishTrip(trip.tripId).also {
            locationPublisher.stop()
            locationOutbox.clearTrip(trip.tripId)
        }
    }

    private suspend fun loadTrip() {
        _state.value = DriverLiveTripUiState.Loading
        runCatching { routes.refreshRoutes() }
        _state.value = try {
            trips.getAssignedTrip()?.let(DriverLiveTripUiState::Ready) ?: DriverLiveTripUiState.NoAssignment
        } catch (error: Exception) {
            DriverLiveTripUiState.Error(error.message ?: "Data perjalanan belum dapat dimuat.")
        }
    }

    private fun mutate(operation: suspend (DriverTripSnapshot) -> DriverTripSnapshot) {
        val current = _state.value as? DriverLiveTripUiState.Ready ?: return
        if (current.actionInProgress) return
        _state.value = current.copy(actionInProgress = true)
        viewModelScope.launch {
            _state.value = try {
                DriverLiveTripUiState.Ready(operation(current.trip))
            } catch (error: Exception) {
                DriverLiveTripUiState.Error(error.message ?: "Perjalanan belum dapat diperbarui.")
            }
        }
    }

    private companion object {
        const val ARRIVAL_RADIUS_METERS = 40.0
        const val STOP_DEMAND_REFRESH_MILLIS = 5_000L
    }
}
