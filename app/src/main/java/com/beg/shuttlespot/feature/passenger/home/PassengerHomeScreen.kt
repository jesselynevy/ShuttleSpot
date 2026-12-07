package com.beg.shuttlespot.feature.passenger.home

// Overview: Defines passenger home screen for the passenger home area of ShuttleSpot.

// Dependencies used by this file.
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.R
import com.beg.shuttlespot.core.model.ActiveTripSnapshot
import com.beg.shuttlespot.core.model.Announcement
import com.beg.shuttlespot.core.model.TripStatus
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.ui.components.AvatarHeader
import com.beg.shuttlespot.core.ui.components.BusStatusCard
import com.beg.shuttlespot.core.ui.components.ErrorState
import com.beg.shuttlespot.core.ui.components.LinkText
import com.beg.shuttlespot.core.ui.components.LoadingState
import com.beg.shuttlespot.core.ui.components.PengumumanHomeCard
import com.beg.shuttlespot.core.ui.components.TodayRideStatus
import com.beg.shuttlespot.core.ui.components.TripSummaryCard
import com.beg.shuttlespot.core.ui.theme.ShuttleSpotTheme
import com.beg.shuttlespot.feature.auth.SessionUiState
import com.beg.shuttlespot.feature.auth.SessionViewModel
import com.beg.shuttlespot.feature.passenger.boarding.BoardingIntentDialog
import com.beg.shuttlespot.feature.passenger.boarding.BoardingIntentViewModel
import com.beg.shuttlespot.core.model.BoardingIntentStatus

@Composable
// Renders the passenger home screen UI section.
fun PassengerHomeScreen(
    onLiveTrip: () -> Unit,
    onRoutes: () -> Unit,
    onAnnouncements: () -> Unit,
    onNotifications: () -> Unit,
    onProfile: () -> Unit,
    viewModel: PassengerHomeViewModel = hiltViewModel(),
    sessionViewModel: SessionViewModel = hiltViewModel(),
    boardingViewModel: BoardingIntentViewModel = hiltViewModel(),
) {
    val trip by viewModel.trip.collectAsState()
    val state by viewModel.state.collectAsState(initial = PassengerHomeUiState(PassengerTripStatus.NO_ACTIVE_BUS))
    val announcements by viewModel.announcements.collectAsState()
    val sessionState by sessionViewModel.state.collectAsState()
    val displayName = (sessionState as? SessionUiState.Ready)?.session?.displayName ?: "Mahasiswa"
    var showBoardingIntent by remember { mutableStateOf(false) }
    val boardingConfirmed by viewModel.boardingConfirmed.collectAsState()
    val boardingState by boardingViewModel.state.collectAsState()
    PassengerHomeContent(
        state = state,
        displayName = displayName,
        announcements = announcements,
        onLiveTrip = onLiveTrip,
        onBoardingIntent = { showBoardingIntent = true },
        onRoutes = onRoutes,
        onAnnouncements = onAnnouncements,
        onNotifications = onNotifications,
        onProfile = onProfile,
        trip = trip,
        boardingConfirmed = boardingConfirmed,
        boardingPending = boardingState.intent?.status == BoardingIntentStatus.PENDING_SYNC,
        boardingAtPickup = boardingState.isBusAtPickupStop,
        passengerBoarded = boardingState.intent?.status == BoardingIntentStatus.BOARDED,
        onConfirmBoarded = boardingViewModel::confirmPassengerBoarded,
    )
    if (showBoardingIntent) BoardingIntentDialog(onDismiss = { showBoardingIntent = false }, viewModel = boardingViewModel)
}

@Composable
// Renders the passenger home content UI section.
fun PassengerHomeContent(
    state: PassengerHomeUiState,
    displayName: String,
    announcements: List<Announcement>,
    onLiveTrip: () -> Unit,
    onBoardingIntent: () -> Unit,
    onRoutes: () -> Unit,
    onAnnouncements: () -> Unit,
    onNotifications: () -> Unit,
    onProfile: () -> Unit,
    trip: ActiveTripSnapshot?,
    boardingConfirmed: Boolean,
    boardingPending: Boolean = false,
    boardingAtPickup: Boolean = false,
    passengerBoarded: Boolean = false,
    onConfirmBoarded: () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AvatarHeader(name = displayName, role = UserRole.PASSENGER, avatar = painterResource(R.drawable.avatar))
        TripSummaryCard(
            routeName = state.primaryRouteName,
            pickupStop = state.primaryPickupStopName,
            todayStatus = if (state.hasConfirmedBoarding) TodayRideStatus.Riding else TodayRideStatus.Undecided,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("Pantauan Perjalanan & Konfirmasi", style = MaterialTheme.typography.titleSmall)
            when {
                state.isLoading -> LoadingState("Memuat status perjalanan")
                state.errorMessage != null -> ErrorState(state.errorMessage)
                else -> {
                    BusStatusCard(
                        busStatus = trip?.status ?: TripStatus.NO_ACTIVE_BUS,
                        onBoardingIntent = onBoardingIntent,
                        boardingConfirmed = boardingConfirmed,
                        boardingPending = boardingPending,
                        boardingAtPickup = boardingAtPickup,
                        passengerBoarded = passengerBoarded,
                        onConfirmBoarded = onConfirmBoarded,
                        progress = trip?.progress ?: 0f,
                        fromStopName = trip?.previousStopName,
                        toStopName = trip?.nextStopName,
                        // Untuk EN_ROUTE = halte tujuan bus; untuk WAITING_AT_OTHERSTOP = halte tempat
                        // bus sedang berhenti. Keduanya sama-sama trip.nextStopName (lihat snapshotFor()).
                        stopName = trip?.nextStopName,
                        eta = trip?.eta?.minutes?.let { "$it menit" },
                        onLiveTrip = onLiveTrip,
                    )
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Pengumuman", style = MaterialTheme.typography.titleSmall)
                LinkText("Lihat Pengumuman", onClick = onAnnouncements)
            }

            PengumumanHomeCard(announcements)
        }
    }
}

// File-level constants and shared definitions.
private val previewState = PassengerHomeUiState(
    status = PassengerTripStatus.EN_ROUTE,
    vehicleLabel = "B 1234 XYZ",
    nextStopName = "Halte ABCD",
    etaMinutes = 5,
    progress = 0.3f,
    canConfirmBoarding = true,
    canViewLiveTrip = true,
)

@Preview(showBackground = true, name = "Light")
@Composable
// Renders the passenger home content preview UI section.
private fun PassengerHomeContentPreview() {
    ShuttleSpotTheme(darkTheme = false) {
        PassengerHomeContent(
            state = previewState,
            displayName = "Jimmy Donaldson",
            announcements = emptyList(),
            onLiveTrip = {},
            onBoardingIntent = {},
            onRoutes = {},
            onAnnouncements = {},
            onNotifications = {},
            onProfile = {},
            trip = null,
            boardingConfirmed = true,
        )
    }
}

@Preview(showBackground = true, name = "Dark")
@Composable
// Renders the passenger home content dark preview UI section.
private fun PassengerHomeContentDarkPreview() {
    ShuttleSpotTheme(darkTheme = true) {
        PassengerHomeContent(
            state = previewState,
            displayName = "Jimmy Donaldson",
            announcements = emptyList(),
            onLiveTrip = {},
            onBoardingIntent = {},
            onRoutes = {},
            onAnnouncements = {},
            onNotifications = {},
            onProfile = {},
            trip = null,
            boardingConfirmed = true,
        )
    }
}
