package com.beg.shuttlespot.feature.driver.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beg.shuttlespot.core.model.Announcement
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.Route
import com.beg.shuttlespot.core.model.RouteDetails
import com.beg.shuttlespot.core.model.StopPassengerDemand
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.model.Vehicle
import com.beg.shuttlespot.data.location.LocationPublisher
import com.beg.shuttlespot.data.repository.AnnouncementRepository
import com.beg.shuttlespot.data.repository.DriverTripRepository
import com.beg.shuttlespot.data.repository.DriverLocationOutbox
import com.beg.shuttlespot.data.repository.NotificationRepository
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DriverHomeUiState {
    data object Loading : DriverHomeUiState
    data class Ready(val trip: DriverTripSnapshot, val actionInProgress: Boolean = false) : DriverHomeUiState
    data class Error(val message: String) : DriverHomeUiState
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class DriverHomeViewModel @Inject constructor(
    private val trips: DriverTripRepository,
    private val locationPublisher: LocationPublisher,
    private val locationOutbox: DriverLocationOutbox,
    private val routes: RouteRepository,
    private val announcementRepository: AnnouncementRepository,
    private val sessions: SessionRepository,
    private val notifications: NotificationRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<DriverHomeUiState>(DriverHomeUiState.Loading)
    val state: StateFlow<DriverHomeUiState> = _state.asStateFlow()

    // A driver only sees announcements of the route of the assigned trip.
    val announcements: StateFlow<List<Announcement>> = state
        .map { (it as? DriverHomeUiState.Ready)?.trip?.routeId.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { routeId -> announcementRepository.observeAnnouncementsForRoute(routeId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    // Daftar halte + nama rute untuk trip yang sedang Ready. Dipakai Driver Home untuk
    // mengisi "Progres Rute"
    val routeDetails: StateFlow<RouteDetails?> = state
        .map { (it as? DriverHomeUiState.Ready)?.trip?.routeId }
        .distinctUntilChanged()
        .flatMapLatest { routeId -> routeId?.let(routes::observeRouteDetails) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val stopDemands: StateFlow<List<StopPassengerDemand>> = state
        .map {
            (it as? DriverHomeUiState.Ready)?.trip
                ?.takeIf { trip -> trip.status == com.beg.shuttlespot.core.model.TripLifecycle.ACTIVE }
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

    init {
        // Follow the push topic of the assigned route (and leave the old one if the route changes).
        viewModelScope.launch {
            state
                .map { (it as? DriverHomeUiState.Ready)?.trip?.routeId }
                .distinctUntilChanged()
                .collect { routeId -> if (!routeId.isNullOrBlank()) runCatching { notifications.updateDriverRoute(routeId) } }
        }
        viewModelScope.launch {
            sessions.observeSession().collectLatest { session ->
                if (session?.role == UserRole.DRIVER && !session.mustChangePassword) loadTrip()
                else _state.value = DriverHomeUiState.Error("Akses ditolak atau bukan driver.")
            }
        }
    }

    fun retry() = viewModelScope.launch { loadTrip() }

    val availableRoutes: StateFlow<List<Route>> = flow {
        emit(runCatching { routes.getAssignedRoutes() }.getOrDefault(emptyList()))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val availableVehicles: StateFlow<List<Vehicle>> = flow {
        emit(runCatching { trips.getActiveVehicles() }.getOrDefault(emptyList()))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    fun createAndStartTrip(routeId: String, vehicleId: String) = viewModelScope.launch {
        _state.value = DriverHomeUiState.Loading
        _state.value = try {
            val trip = trips.createTrip(routeId, vehicleId)
            val started = trips.startTrip(trip.tripId)
            locationPublisher.start(started.tripId)
            DriverHomeUiState.Ready(started)
        } catch (error: Exception) {
            DriverHomeUiState.Error(error.message ?: "Perjalanan belum dapat dibuat.")
        }
    }

    fun startTrip() = mutate { trip ->
        trips.startTrip(trip.tripId).also { locationPublisher.start(it.tripId) }
    }

    fun advanceStop() = mutate { trip -> trips.advanceStop(trip.tripId) }

    fun finishTrip() = mutate { trip ->
        trips.finishTrip(trip.tripId).also {
            locationPublisher.stop()
            locationOutbox.clearTrip(trip.tripId)
        }
    }

    fun publishAnnouncement(
        title: String,
        body: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val currentReady = _state.value as? DriverHomeUiState.Ready
        val routeId = currentReady?.trip?.routeId
        if (routeId.isNullOrBlank()) {
            onError("Belum ada rute yang ditugaskan, pengumuman belum dapat dikirim.")
            return
        }

        viewModelScope.launch {
            try {
                val session = sessions.observeSession().firstOrNull()
                val authorId = session?.profileId ?: "driver_id"

                announcementRepository.publishAnnouncement(
                    authorId = authorId,
                    routeId = routeId,
                    title = title,
                    body = body,
                )
                onSuccess()
            } catch (e: Exception) {
                onError(e.message ?: "Pengumuman belum dapat dikirim.")
            }
        }
    }

    private suspend fun loadTrip() {
        _state.value = DriverHomeUiState.Loading
        runCatching { routes.refreshRoutes() }
        _state.value = try {
            val assigned = trips.getAssignedTrip()
            if (assigned != null) {
                DriverHomeUiState.Ready(assigned)
            } else {
                val assignedRoutes = routes.getAssignedRoutes()
                val activeVehicles = trips.getActiveVehicles()
                val routeId = assignedRoutes.firstOrNull()?.id ?: "10000000-0000-0000-0000-000000000001"
                val vehicleId = activeVehicles.firstOrNull()?.id ?: "3600db9c-df98-46b7-a21e-3bc25be74282"
                val created = trips.createTrip(routeId, vehicleId)
                DriverHomeUiState.Ready(created)
            }
        } catch (error: Exception) {
            DriverHomeUiState.Error(error.message ?: "Data perjalanan belum dapat dimuat.")
        }
    }

    private fun mutate(operation: suspend (DriverTripSnapshot) -> DriverTripSnapshot) {
        val current = _state.value as? DriverHomeUiState.Ready ?: return
        if (current.actionInProgress) return
        _state.value = current.copy(actionInProgress = true)
        viewModelScope.launch {
            _state.value = try {
                DriverHomeUiState.Ready(operation(current.trip))
            } catch (error: Exception) {
                DriverHomeUiState.Error(error.message ?: "Perjalanan belum dapat diperbarui.")
            }
        }
    }

    private companion object {
        const val STOP_DEMAND_REFRESH_MILLIS = 5_000L
    }
}
