package com.beg.shuttlespot.feature.driver.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.R
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.Stop
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.ui.components.AvatarHeader
import com.beg.shuttlespot.core.ui.components.DriverBusStatusCard
import com.beg.shuttlespot.core.ui.components.DriverStopState
import com.beg.shuttlespot.core.ui.components.DriverStopUi
import com.beg.shuttlespot.core.ui.components.DriverStatusStrip
import com.beg.shuttlespot.feature.auth.SessionUiState
import com.beg.shuttlespot.feature.auth.SessionViewModel

@Composable
fun DriverHomeScreen(
    onLiveTrip: () -> Unit,
    viewModel: DriverHomeViewModel = hiltViewModel(),
    sessionViewModel: SessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val routeDetails by viewModel.routeDetails.collectAsState()
    val sessionState by sessionViewModel.state.collectAsState()
    val driverName = (sessionState as? SessionUiState.Ready)?.session?.displayName ?: "Driver"
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            results[Manifest.permission.POST_NOTIFICATIONS] == true
        if (locationGranted && notificationsGranted) viewModel.startTrip()
    }

    val requestStartTrip: () -> Unit = {
        val fineGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

        if ((fineGranted || coarseGranted) && notificationGranted) {
            viewModel.startTrip()
        } else {
            permissionLauncher.launch(buildList {
                if (!fineGranted) add(Manifest.permission.ACCESS_FINE_LOCATION)
                if (!coarseGranted) add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray())
        }
    }

    val trip = (state as? DriverHomeUiState.Ready)?.trip
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AvatarHeader(name = driverName, role = UserRole.DRIVER, avatar = painterResource(R.drawable.avatar))
        DriverStatusStrip(
            dutyStatus = "Bertugas",
            shift = "06:00 - 14:00",
            tripIndex = trip?.currentStopSequence ?: 0,
            tripTotal = trip?.totalStops ?: 0,
        )

        when (val current = state) {
            DriverHomeUiState.Loading -> Text("Memuat perjalanan…")
            DriverHomeUiState.NoAssignment -> Text(stringResource(R.string.driver_active_trip_missing))
            is DriverHomeUiState.Error -> {
                Text(current.message, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = viewModel::retry) { Text(stringResource(R.string.driver_retry)) }
            }
            is DriverHomeUiState.Ready -> {
                Text("Pantauan Perjalanan Anda", style = MaterialTheme.typography.titleSmall)
                DriverBusStatusCard(
                    status = current.trip.status,
                    stops = buildDriverStops(current.trip, routeDetails?.stops.orEmpty()),
                    nextStopName = current.trip.nextStopName,
                    eta = null,
                    startEnabled = !current.actionInProgress,
                    startLabel = stringResource(R.string.driver_start_trip),
                    onStartTrip = requestStartTrip,
                    onLiveTrip = onLiveTrip,
                )
            }
        }
    }
}

private fun buildDriverStops(trip: DriverTripSnapshot, stops: List<Stop>): List<DriverStopUi> =
    stops.sortedBy { it.sequence }.map { stop ->
        val stopState = when {
            trip.status == TripLifecycle.NOT_STARTED -> DriverStopState.UPCOMING
            stop.sequence < trip.currentStopSequence -> DriverStopState.DONE
            stop.sequence == trip.currentStopSequence -> DriverStopState.CURRENT
            stop.sequence == trip.currentStopSequence + 1 -> DriverStopState.NEXT
            else -> DriverStopState.UPCOMING
        }
        DriverStopUi(
            name = stop.name,
            scheduledTime = stop.scheduledTime ?: "-",
            passengerCount = if (stopState == DriverStopState.CURRENT) trip.waitingPassengerCount else 0,
            state = stopState,
        )
    }
