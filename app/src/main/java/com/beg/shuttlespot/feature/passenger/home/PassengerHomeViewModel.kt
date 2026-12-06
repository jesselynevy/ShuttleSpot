package com.beg.shuttlespot.feature.passenger.home

// Overview: Defines passenger home view model for the passenger home area of ShuttleSpot.

// Dependencies used by this file.
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beg.shuttlespot.core.model.ActiveTripSnapshot
import com.beg.shuttlespot.core.model.Announcement
import com.beg.shuttlespot.core.model.BoardingIntentStatus
import com.beg.shuttlespot.core.model.TripStatus
import com.beg.shuttlespot.data.repository.AnnouncementRepository
import com.beg.shuttlespot.data.repository.PassengerTripRepository
import com.beg.shuttlespot.data.repository.RouteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
// Defines the passenger home view model type.
class PassengerHomeViewModel @Inject constructor(
    private val repository: PassengerTripRepository,
    routeRepository: RouteRepository,
    announcementRepository: AnnouncementRepository,
) : ViewModel() {

    val announcements: StateFlow<List<Announcement>> = announcementRepository.observeAnnouncements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trip: StateFlow<ActiveTripSnapshot?> = routeRepository.observePrimarySelection()
        .flatMapLatest { selection ->
            selection?.let { repository.observeActiveTrip(it.routeId) } ?: flowOf(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val boardingConfirmed: StateFlow<Boolean> = routeRepository.observePrimarySelection()
        .flatMapLatest { selection ->
            if (selection == null) flowOf(false)
            else trip.flatMapLatest { activeTrip ->
                activeTrip?.let {
                    repository.observeBoardingIntent(it.tripId, selection.pickupStopId)
                        .map { intent -> intent?.status in setOf(BoardingIntentStatus.CONFIRMED, BoardingIntentStatus.PENDING_SYNC) }
                } ?: flowOf(false)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val state: StateFlow<PassengerHomeUiState> = routeRepository.observePrimarySelection()
        .flatMapLatest { selection ->
            selection?.let { primarySelection ->
                routeRepository.observeRouteDetails(primarySelection.routeId).flatMapLatest { details ->
                    val routeName = details?.route?.name ?: "Belum pilih"
                    val pickupStopName = details?.stops
                        ?.find { it.id == primarySelection.pickupStopId }
                        ?.name
                        ?: "Belum pilih"

                    repository.observeActiveTrip(primarySelection.routeId).flatMapLatest { snapshot ->
                        snapshot?.let { activeTrip ->
                            repository.observeBoardingIntent(activeTrip.tripId, primarySelection.pickupStopId)
                                .map { intent ->
                                    toPassengerHomeUiState(
                                        snapshot = activeTrip,
                                        hasConfirmedBoarding = intent?.status in setOf(BoardingIntentStatus.CONFIRMED, BoardingIntentStatus.PENDING_SYNC),
                                        primaryRouteName = routeName,
                                        primaryPickupStopName = pickupStopName,
                                    )
                                }
                        } ?: flowOf(
                            toPassengerHomeUiState(
                                snapshot = null,
                                primaryRouteName = routeName,
                                primaryPickupStopName = pickupStopName,
                            )
                        )
                    }
                }
            } ?: flowOf(toPassengerHomeUiState(null))
        }
        .map { homeState -> homeState.copy(isLoading = false) }
        .catch { emit(PassengerHomeUiState(PassengerTripStatus.NO_ACTIVE_BUS, isLoading = false, errorMessage = "Status bus belum dapat dimuat.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PassengerHomeUiState(PassengerTripStatus.NO_ACTIVE_BUS, isLoading = true))
}

// Defines the passenger home ui state type.
data class PassengerHomeUiState(
    val status: PassengerTripStatus,
    val vehicleLabel: String? = null,
    val nextStopName: String? = null,
    val etaMinutes: Int? = null,
    val progress: Float = 0f,
    val lastUpdatedEpochMillis: Long? = null,
    val isStale: Boolean = false,
    val canConfirmBoarding: Boolean = false,
    val hasConfirmedBoarding: Boolean = false,
    val primaryRouteName: String = "Belum pilih",
    val primaryPickupStopName: String = "Belum pilih",
    val canViewLiveTrip: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

// Defines the passenger trip status type.
enum class PassengerTripStatus(val label: String) {
    NO_ACTIVE_BUS("Tidak ada perjalanan aktif"),
    EN_ROUTE("Dalam perjalanan"),
    AT_PICKUP("Tiba di halte jemput"),
    WAITING_AT_OTHERSTOP("Bus sedang menunggu di halte lain"),
    MISSED("Bus sudah lewat"),
    RIDING("Sedang dalam perjalanan"),
    COMPLETED("Perjalanan selesai"),
    NOT_STARTED("Belum beroperasi")
}

// Prepares or returns to passenger home ui state.
internal fun toPassengerHomeUiState(
    snapshot: ActiveTripSnapshot?,
    hasConfirmedBoarding: Boolean = false,
    primaryRouteName: String = "Belum pilih",
    primaryPickupStopName: String = "Belum pilih",
): PassengerHomeUiState {
    if (snapshot == null) {
        return PassengerHomeUiState(
            status = PassengerTripStatus.NO_ACTIVE_BUS,
            primaryRouteName = primaryRouteName,
            primaryPickupStopName = primaryPickupStopName,
        )
    }

    val status = when (snapshot.status) {
        TripStatus.NO_ACTIVE_BUS -> PassengerTripStatus.NO_ACTIVE_BUS
        TripStatus.EN_ROUTE -> PassengerTripStatus.EN_ROUTE
        TripStatus.AT_PICKUP -> PassengerTripStatus.AT_PICKUP
        TripStatus.WAITING_AT_OTHERSTOP -> PassengerTripStatus.WAITING_AT_OTHERSTOP
        TripStatus.MISSED -> PassengerTripStatus.MISSED
        TripStatus.RIDING -> PassengerTripStatus.RIDING
        TripStatus.COMPLETED -> PassengerTripStatus.COMPLETED
        TripStatus.NOT_STARTED -> PassengerTripStatus.NOT_STARTED
    }
    val isActive = status == PassengerTripStatus.EN_ROUTE || status == PassengerTripStatus.AT_PICKUP ||
        status == PassengerTripStatus.WAITING_AT_OTHERSTOP || status == PassengerTripStatus.RIDING
    return PassengerHomeUiState(
        status = status,
        vehicleLabel = snapshot.vehicleLabel,
        nextStopName = snapshot.nextStopName,
        etaMinutes = snapshot.eta.minutes,
        progress = snapshot.progress.coerceIn(0f, 1f),
        lastUpdatedEpochMillis = snapshot.lastUpdatedEpochMillis,
        isStale = snapshot.eta.isStale,
        canConfirmBoarding = !hasConfirmedBoarding && (status == PassengerTripStatus.EN_ROUTE || status == PassengerTripStatus.AT_PICKUP || status == PassengerTripStatus.WAITING_AT_OTHERSTOP),
        hasConfirmedBoarding = hasConfirmedBoarding,
        primaryRouteName = primaryRouteName,
        primaryPickupStopName = primaryPickupStopName,
        canViewLiveTrip = isActive
    )
}
